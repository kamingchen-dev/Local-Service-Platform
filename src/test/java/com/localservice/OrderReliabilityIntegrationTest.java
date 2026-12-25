package com.localservice;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localservice.dto.Result;
import com.localservice.dto.UserDTO;
import com.localservice.entity.Voucher;
import com.localservice.entity.VoucherOrder;
import com.localservice.rabbitmq.MQReceiver;
import com.localservice.rabbitmq.MQSender;
import com.localservice.service.IVoucherOrderService;
import com.localservice.service.IVoucherService;
import com.localservice.service.OrderReservations;
import com.localservice.service.SeckillOrderProcessor;
import com.localservice.utils.UserHolder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

// Exercise the actual MySQL, Redis and RabbitMQ services in a disposable Compose project.
@EnabledIfEnvironmentVariable(named = "RUN_ORDER_RELIABILITY_TESTS", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrderReliabilityIntegrationTest {
    private static final long MEMBER_ID = 1;
    private static final String PENDING_INDEX = "seckill:pending";

    private ConfigurableApplicationContext app;

    @BeforeAll
    void startApplication() {
        app = new SpringApplicationBuilder(LocalServiceApplication.class, PublisherConfiguration.class)
                .web(WebApplicationType.NONE)
                .run("--localservice.demo.enabled=true", "--localservice.seckill.reservation-timeout-ms=30000",
                        "--localservice.seckill.reconcile-delay-ms=200");
    }

    @AfterAll
    void stopApplication() {
        if (app != null) {
            app.close();
        }
    }

    @Test
    void consumerFailureAndRepeatedRecoveryRestoreStockOnlyOnce() throws Exception {
        long voucherId = createSale();
        String check = "it_order_insert_" + voucherId;
        jdbc().execute("ALTER TABLE tb_voucher_order ADD CONSTRAINT " + check + " CHECK (voucher_id <> " + voucherId + ")");
        VoucherOrder rejected;
        try {
            rejected = orderFrom(purchase(voucherId, PublishMode.NORMAL), voucherId);
            awaitState(rejected, "Rejected");
            assertRejected(rejected);
        } finally {
            jdbc().execute("ALTER TABLE tb_voucher_order DROP CHECK " + check);
        }

        MQReceiver receiver = app.getBean(MQReceiver.class);
        String failedDelivery = app.getBean(ObjectMapper.class).writeValueAsString(rejected);
        receiver.recoverSeckillOrder(failedDelivery);
        receiver.recoverSeckillOrder(failedDelivery);
        receiver.receiveSeckillMessage(failedDelivery);
        assertRejected(rejected);

        VoucherOrder confirmed = orderFrom(purchase(voucherId, PublishMode.NORMAL), voucherId);
        awaitState(confirmed, "Confirmed");
        receiver.recoverSeckillOrder(failedDelivery);
        String confirmedDelivery = app.getBean(ObjectMapper.class).writeValueAsString(confirmed);
        receiver.receiveSeckillMessage(confirmedDelivery);
        receiver.recoverSeckillOrder(confirmedDelivery);
        assertConfirmed(confirmed);
    }

    @Test
    void ambiguousPublishWithoutDeliveryExpiresThroughTheScheduler() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.CONNECT_ERROR), voucherId);
        assertPending(order);
        assertEquals(0, redisStock(voucherId));
        assertEquals(1, databaseStock(voucherId));
        makeDue(order);
        awaitState(order, "Rejected");
        assertRejected(order);
    }

    @Test
    void deliveredOrderCommitsEvenWhenThePublisherNeverSeesAConfirm() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.LOST_CONFIRM), voucherId);
        awaitState(order, "Confirmed");
        assertFalse(app.getBean(SeckillOrderProcessor.class).reconcileExpired(order));
        assertConfirmed(order);
    }

    @Test
    void serializationFailureCompensatesBeforeReturningFailure() {
        long voucherId = createSale();
        Result result = purchase(voucherId, PublishMode.SERIALIZATION_ERROR);
        assertFalse(result.getSuccess());
        assertEquals(1, redisStock(voucherId));
        assertEquals(1, databaseStock(voucherId));
        assertEquals(0, orderCount(voucherId));
        assertFalse(hasBuyer(voucherId));
    }

    @Test
    void persistedPendingReservationSurvivesApplicationRestart() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.SILENT), voucherId);
        assertPending(order);

        stopApplication();
        startApplication();

        assertPending(order);
        makeDue(order);
        awaitState(order, "Rejected");
        assertRejected(order);
    }

    @Test
    void startupAdoptsAnUnexpiredReservationFromBeforeTheDeadlineIndex() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.SILENT), voucherId);
        redis().opsForZSet().remove(PENDING_INDEX, order.getId().toString());
        redis().expire(statusKey(order), 1, TimeUnit.HOURS);

        stopApplication();
        startApplication();

        awaitState(order, "Rejected");
        assertRejected(order);
    }

    @Test
    void reconciliationWaitsForTheConsumerToCommitBeforeExaminingTheOrder() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.SILENT), voucherId);
        SeckillOrderProcessor processor = app.getBean(SeckillOrderProcessor.class);

        assertFalse(whileHoldingTransaction(() -> {
            assertTrue(processor.persist(order));
            makeDue(order);
        }, () -> processor.reconcileExpired(order)));

        assertConfirmed(order);
    }

    @Test
    void consumerCannotPersistAfterReconciliationWinsTheStockLock() throws Exception {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.SILENT), voucherId);
        SeckillOrderProcessor processor = app.getBean(SeckillOrderProcessor.class);

        assertFalse(whileHoldingTransaction(() -> {
            jdbc().queryForObject("SELECT stock FROM tb_seckill_voucher WHERE voucher_id = ? FOR UPDATE",
                    Integer.class, voucherId);
            makeDue(order);
            assertTrue(processor.reconcileExpired(order));
        }, () -> processor.persist(order)));

        assertRejected(order);
    }

    @Test
    void unusableDeadlineIndexDoesNotLeaveStockReserved() {
        String prefix = "test:reservation:" + UUID.randomUUID();
        String stock = prefix + ":stock";
        String buyers = prefix + ":buyers";
        String status = prefix + ":status";
        String index = prefix + ":index";
        redis().opsForValue().set(stock, "1", 1, TimeUnit.MINUTES);
        redis().opsForValue().set(index, "invalid index type", 1, TimeUnit.MINUTES);

        assertThrows(DataAccessException.class, () -> runScript("seckill.lua", Arrays.asList(stock, buyers, status, index),
                "1", "1:1", "1", Long.toString(System.currentTimeMillis() + 30000)));

        assertEquals("1", redis().opsForValue().get(stock));
        assertFalse(redis().opsForSet().isMember(buyers, "1"));
        assertNull(redis().opsForValue().get(status));
    }

    @Test
    void failedStockRestorationCanBeRetriedWithoutLosingTheBuyerMarker() {
        long voucherId = createSale();
        VoucherOrder order = orderFrom(purchase(voucherId, PublishMode.SILENT), voucherId);
        String stockKey = "seckill:stock:" + voucherId;
        redis().opsForValue().set(stockKey, "invalid stock counter");

        OrderReservations reservations = app.getBean(OrderReservations.class);
        assertThrows(DataAccessException.class, () -> reservations.reject(order));
        assertPending(order);
        assertTrue(hasBuyer(voucherId));

        redis().opsForValue().set(stockKey, "0");
        SeckillOrderProcessor processor = app.getBean(SeckillOrderProcessor.class);
        assertTrue(processor.rejectIfUnstored(order));
        assertFalse(processor.rejectIfUnstored(order));
        assertRejected(order);
    }

    @Test
    void slidingWindowCountsTwoRequestsAtTheSameMillisecond() {
        List<String> keys = Collections.singletonList("test:rate-limit:" + UUID.randomUUID());
        String now = Long.toString(System.currentTimeMillis());

        assertEquals(Long.valueOf(1), runScript("limiter.lua", keys, "60", "2", now, "first"));
        assertEquals(Long.valueOf(2), runScript("limiter.lua", keys, "60", "2", now, "second"));
        assertEquals(Long.valueOf(0), runScript("limiter.lua", keys, "60", "2", now, "third"));
    }

    private Long runScript(String path, List<String> keys, String... arguments) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(Long.class);
        return redis().execute(script, keys, (Object[]) arguments);
    }

    private boolean whileHoldingTransaction(Runnable first, Callable<Boolean> competing) throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        AtomicReference<Future<Boolean>> other = new AtomicReference<>();
        try {
            app.getBean(TransactionTemplate.class).executeWithoutResult(tx -> {
                first.run();
                CountDownLatch started = new CountDownLatch(1);
                Future<Boolean> result = worker.submit(() -> {
                    started.countDown();
                    return competing.call();
                });
                other.set(result);
                assertTrue(assertDoesNotThrow(() -> started.await(5, TimeUnit.SECONDS)));
                assertThrows(TimeoutException.class, () -> result.get(250, TimeUnit.MILLISECONDS));
            });
            return other.get().get(10, TimeUnit.SECONDS);
        } finally {
            worker.shutdownNow();
        }
    }

    private long createSale() {
        LocalDateTime now = LocalDateTime.now();
        Voucher sale = new Voucher().setShopId(1L).setTitle("Order reliability fixture").setSubTitle("Test voucher")
                .setRules("One per member").setPayValue(300L).setActualValue(500L).setStock(1)
                .setBeginTime(now.minusMinutes(2)).setEndTime(now.plusHours(1));
        app.getBean(IVoucherService.class).addSeckillVoucher(sale);
        return sale.getId();
    }

    private Result purchase(long voucherId, PublishMode mode) {
        TestPublisher sender = app.getBean(TestPublisher.class);
        UserDTO member = new UserDTO();
        member.setId(MEMBER_ID);
        sender.mode = mode;
        UserHolder.saveUser(member);
        try {
            return app.getBean(IVoucherOrderService.class).seckillVoucher(voucherId);
        } finally {
            UserHolder.removeUser();
            sender.mode = PublishMode.NORMAL;
        }
    }

    private VoucherOrder orderFrom(Result result, long voucherId) {
        assertTrue(result.getSuccess(), result.getErrorMsg());
        return new VoucherOrder().setId(Long.parseLong(result.getData().toString()))
                .setVoucherId(voucherId).setUserId(MEMBER_ID);
    }

    private void makeDue(VoucherOrder order) {
        assertNotNull(redis().opsForZSet().score(PENDING_INDEX, order.getId().toString()));
        redis().opsForZSet().add(PENDING_INDEX, order.getId().toString(), System.currentTimeMillis() - 1);
    }

    private void assertPending(VoucherOrder order) {
        assertEquals(state(order, "Pending"), redis().opsForValue().get(statusKey(order)));
        assertEquals(Long.valueOf(-1), redis().getExpire(statusKey(order)));
        assertNotNull(redis().opsForZSet().score(PENDING_INDEX, order.getId().toString()));
    }

    private void awaitState(VoucherOrder order, String state) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        while (System.nanoTime() < deadline) {
            if (state(order, state).equals(redis().opsForValue().get(statusKey(order)))) {
                return;
            }
            Thread.sleep(50);
        }
        fail("Order " + order.getId() + " did not become " + state);
    }

    private void assertRejected(VoucherOrder order) {
        assertEquals(state(order, "Rejected"), redis().opsForValue().get(statusKey(order)));
        assertNull(redis().opsForZSet().score(PENDING_INDEX, order.getId().toString()));
        assertFalse(hasBuyer(order.getVoucherId()));
        assertEquals(1, redisStock(order.getVoucherId()));
        assertEquals(1, databaseStock(order.getVoucherId()));
        assertEquals(0, orderCount(order.getVoucherId()));
    }

    private void assertConfirmed(VoucherOrder order) {
        assertEquals(state(order, "Confirmed"), redis().opsForValue().get(statusKey(order)));
        assertNull(redis().opsForZSet().score(PENDING_INDEX, order.getId().toString()));
        assertTrue(hasBuyer(order.getVoucherId()));
        assertEquals(0, redisStock(order.getVoucherId()));
        assertEquals(0, databaseStock(order.getVoucherId()));
        assertEquals(1, orderCount(order.getVoucherId()));
        assertEquals(1, jdbc().queryForObject("SELECT COUNT(*) FROM tb_voucher_order WHERE id = ?", Integer.class,
                order.getId()).intValue());
    }

    private String state(VoucherOrder order, String state) {
        return MEMBER_ID + ":" + order.getVoucherId() + ":" + state;
    }

    private String statusKey(VoucherOrder order) {
        return "seckill:status:" + order.getId();
    }

    private boolean hasBuyer(long voucherId) {
        return Boolean.TRUE.equals(redis().opsForSet().isMember("seckill:order:" + voucherId, Long.toString(MEMBER_ID)));
    }

    private int redisStock(long voucherId) {
        return Integer.parseInt(redis().opsForValue().get("seckill:stock:" + voucherId));
    }

    private int databaseStock(long voucherId) {
        return jdbc().queryForObject("SELECT stock FROM tb_seckill_voucher WHERE voucher_id = ?", Integer.class, voucherId);
    }

    private int orderCount(long voucherId) {
        return jdbc().queryForObject("SELECT COUNT(*) FROM tb_voucher_order WHERE voucher_id = ?", Integer.class, voucherId);
    }

    private JdbcTemplate jdbc() {
        return app.getBean(JdbcTemplate.class);
    }

    private StringRedisTemplate redis() {
        return app.getBean(StringRedisTemplate.class);
    }

    enum PublishMode { NORMAL, CONNECT_ERROR, SILENT, LOST_CONFIRM, SERIALIZATION_ERROR }

    @TestConfiguration
    static class PublisherConfiguration {
        @Primary
        @Bean
        TestPublisher testPublisher(RabbitTemplate rabbit, ObjectMapper json) {
            return new TestPublisher(rabbit, json);
        }
    }

    static class TestPublisher extends MQSender {
        private PublishMode mode = PublishMode.NORMAL;

        TestPublisher(RabbitTemplate rabbit, ObjectMapper json) {
            super(rabbit, json);
        }

        @Override
        public CorrelationData sendSeckillMessage(VoucherOrder order) throws JsonProcessingException {
            switch (mode) {
                case CONNECT_ERROR:
                    throw new AmqpConnectException(new IOException("Test publisher did not reach the broker"));
                case SERIALIZATION_ERROR:
                    throw new JsonProcessingException("Test encoding failed before publish") { };
                case LOST_CONFIRM:
                    super.sendSeckillMessage(order);
                    return new CorrelationData(order.getId().toString());
                case SILENT:
                    return new CorrelationData(order.getId().toString());
                default:
                    return super.sendSeckillMessage(order);
            }
        }
    }
}
