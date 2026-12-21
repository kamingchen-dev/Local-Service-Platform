const main = document.querySelector("#main");
const navigation = document.querySelector("#navigation");
const feedback = document.querySelector("#feedback");
const state = {
  token: sessionStorage.getItem("local-service.session"),
  user: null,
  demo: false,
  categories: [],
  filters: { name: "", type: "", nearby: false },
  feed: "hot",
  pending: JSON.parse(sessionStorage.getItem("local-service.pending") || "[]"),
  next: null,
  routeVersion: 0,
};

const fallbackImage = "/images/harbour-table.jpg";
const ordersPerPage = 10;
const hkd = new Intl.NumberFormat("en-HK", { style: "currency", currency: "HKD", currencyDisplay: "narrowSymbol" });
const localTime = new Intl.DateTimeFormat("en-HK", { dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Hong_Kong" });

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, char => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;",
  }[char]));
}

function imagePath(value) {
  const path = (value || "").split(",")[0];
  return /^\/(images|uploads\/blogs)\/[\w.-]+$/.test(path) ? path : fallbackImage;
}

function dateLabel(value) {
  if (!value) return "";
  const date = new Date(value.endsWith("Z") ? value : value + "Z");
  return Number.isNaN(date.getTime()) ? "" : localTime.format(date);
}

function rememberPending(ids) {
  state.pending = ids;
  sessionStorage.setItem("local-service.pending", JSON.stringify(ids));
}

function forgetSession() {
  state.token = null;
  state.user = null;
  sessionStorage.removeItem("local-service.session");
  rememberPending([]);
  drawNav();
}

async function api(path, { method = "GET", body, auth = true } = {}) {
  const headers = {};
  if (auth && state.token) headers.Authorization = "Bearer " + state.token;
  let payload = body;
  if (body && !(body instanceof FormData)) {
    headers["Content-Type"] = "application/json";
    payload = JSON.stringify(body);
  }
  const response = await fetch(path, { method, headers, body: payload });
  if (response.status === 401) {
    if (auth) forgetSession();
    throw new Error("Please sign in to continue.");
  }
  if (response.status === 403) throw new Error("This action requires a manager account.");
  if (response.status === 413) throw new Error("Choose an image up to 5 MB.");
  if (!response.ok) throw new Error("The service is temporarily unavailable.");
  const result = await response.json();
  if (!result.success) throw new Error(result.errorMsg || "This action could not be completed.");
  return result;
}

function notify(text, failed = false) {
  feedback.textContent = text;
  feedback.classList.toggle("error", failed);
  clearTimeout(notify.timer);
  notify.timer = setTimeout(() => { feedback.textContent = ""; }, 6000);
}

function show(html, version) {
  if (version === state.routeVersion) main.innerHTML = html;
}

function route() {
  const [page, detail, fromPage] = location.hash.slice(1).split("/");
  return { page: page || "explore", detail, fromPage };
}

function go(page) {
  if (location.hash === "#" + page) render();
  else location.hash = page;
}

function requireMember(next) {
  if (state.user) return true;
  state.next = next;
  go("login");
  return false;
}

function drawNav() {
  const current = route().page;
  const link = (path, title, className = "") => {
    const selected = (current === path || (path === "explore" && current === "shop")) ? ' aria-current="page"' : "";
    return `<a class="${className}" href="#${path}"${selected}>${title}</a>`;
  };
  navigation.innerHTML = link("explore", "Explore") + link("reviews", "Reviews")
    + (state.user ? link("orders", "Orders") + link("profile", "Profile") : link("login", "Sign in", "account"));
}

function shopCard(shop) {
  return `<article class="card"><a href="#shop/${shop.id}">
    <img src="${imagePath(shop.images)}" alt="" loading="lazy">
    <div class="card-content">
      <div class="meta"><span>${escapeHtml(shop.area || "Local shops")}</span>
        ${shop.distance == null ? "" : `<span>· ${Math.round(shop.distance)} m away</span>`}</div>
      <h3>${escapeHtml(shop.name)}</h3>
      <div class="meta"><span class="rating">★ ${(Number(shop.score || 0) / 10).toFixed(1)}</span>
        ${shop.avgPrice ? `<span>· HK$${escapeHtml(shop.avgPrice)} per person</span>` : ""}</div>
    </div></a></article>`;
}

async function shopPage(page) {
  const { type, name, nearby } = state.filters;
  const query = new URLSearchParams({ name, current: page });
  if (type) query.set("typeId", type);
  if (nearby && !name) {
    const types = type ? [type] : state.categories.map(category => category.id);
    const results = await Promise.all(types.map(id => api(
      `/shop/of/type?typeId=${id}&current=${page}&x=114.1577&y=22.2819`, { auth: false }
    )));
    const items = results.flatMap(result => result.data || []).sort((a, b) => a.distance - b.distance);
    return { items, more: results.some(result => (result.data || []).length === 5) };
  }
  const result = await api("/shop/of/name?" + query, { auth: false });
  return { items: result.data || [], more: page * 10 < (result.total || 0) };
}

async function explore(version) {
  const { type, name, nearby } = state.filters;
  const filters = ["", ...state.categories.map(category => String(category.id))].map(id => {
    const label = id ? state.categories.find(category => String(category.id) === id).name : "All shops";
    return `<button class="chip" type="button" data-action="category" data-id="${id}" aria-pressed="${type === id}">${escapeHtml(label)}</button>`;
  }).join("");
  show(`<section class="hero" aria-labelledby="discover-title">
    <div class="hero-content">
      <p class="eyebrow">Central · Sheung Wan</p>
      <h1 id="discover-title">Discover local shops</h1>
      <p class="lead">Find somewhere to eat, read member reviews, and reserve a voucher for your visit.</p>
      <form id="search-form" role="search">
        <input type="search" name="name" aria-label="Search shops by name" placeholder="Search shops by name" maxlength="80" value="${escapeHtml(name)}">
        <button class="button">Search</button>
      </form>
    </div>
    <img src="/images/harbour-table.jpg" alt="A warm restaurant interior with tables ready for guests">
  </section>
  <section class="section" aria-labelledby="shops-heading">
    <div class="section-heading">
      <div><h2 id="shops-heading">Explore shops</h2><p>${nearby ? "Within 5 km of Central, sorted by distance." : "Browse restaurants and coffee shops."}</p></div>
      <button class="button secondary" type="button" data-action="nearby" aria-pressed="${nearby}">${nearby ? "Show all locations" : "Near Central"}</button>
    </div>
    <div class="filters" aria-label="Shop categories">${filters}</div>
    <div class="cards gap" id="shop-results"></div>
    <div class="gap" id="shop-next"><p class="notice" role="status">Loading shops…</p></div>
  </section>`, version);
  await addShops(1, version);
}

async function addShops(page, version = state.routeVersion) {
  const { items, more } = await shopPage(page);
  if (version !== state.routeVersion) return;
  const results = document.querySelector("#shop-results");
  if (!results) return;
  results.insertAdjacentHTML("beforeend", items.map(shopCard).join(""));
  document.querySelector("#shop-next").innerHTML = more
    ? `<button class="button secondary" data-action="more-shops" data-id="${page + 1}">Load more shops</button>`
    : !items.length && page === 1 ? '<p class="notice">No shops match your search.</p>' : "";
}

function voucherCard(voucher, showDetails = true) {
  const flash = voucher.type === 1;
  const now = Date.now();
  const starts = voucher.beginTime ? Date.parse(voucher.beginTime + "Z") : null;
  const ends = voucher.endTime ? Date.parse(voucher.endTime + "Z") : null;
  const closed = flash && (voucher.stock < 1 || now < starts || now >= ends);
  const unavailableText = now < starts ? "Starts soon" : now >= ends ? "Sale ended" : "Sold out";
  return `<article class="voucher">
    <span class="tag">${flash ? "Flash sale" : "Regular voucher"}</span>
    <h3>${escapeHtml(voucher.title)}</h3>
    <p class="muted">${escapeHtml(voucher.rules || voucher.subTitle || "")}</p>
    <div class="meta"><span class="price">${hkd.format(voucher.payValue / 100)}</span>
      <span>· ${hkd.format(voucher.actualValue / 100)} value</span></div>
    ${flash ? `<p class="muted">${escapeHtml(dateLabel(voucher.beginTime))} to ${escapeHtml(dateLabel(voucher.endTime))} · ${voucher.stock} left</p>` : ""}
    <div class="actions">
      <button class="button" data-action="${flash ? "reserve" : "claim"}" data-id="${voucher.id}" ${closed ? "disabled" : ""}>
        ${closed ? unavailableText : flash ? "Reserve voucher" : "Claim voucher"}
      </button>
      ${showDetails && !flash ? `<a class="button secondary" href="#voucher/${voucher.id}">View details</a>` : ""}
    </div>
  </article>`;
}

async function shopDetail(id, version) {
  const [detail, offers] = await Promise.all([
    api("/shop/" + id, { auth: false }), api("/voucher/list/" + id, { auth: false }),
  ]);
  const shop = detail.data;
  show(`<a class="back" href="#explore">← Explore shops</a>
  <section class="detail">
    <img src="${imagePath(shop.images)}" alt="">
    <div class="panel">
      <p class="eyebrow">${escapeHtml(shop.area)}</p>
      <h1>${escapeHtml(shop.name)}</h1>
      <div class="meta"><span class="rating">★ ${(Number(shop.score || 0) / 10).toFixed(1)}</span>
        ${shop.avgPrice ? `<span>· HK$${escapeHtml(shop.avgPrice)} per person</span>` : ""}</div>
      <p>${escapeHtml(shop.address)}</p>
      <p class="muted">${shop.openHours ? "Open " + escapeHtml(shop.openHours) : ""}</p>
      <div class="actions"><a class="button secondary" href="#write/${id}">Write a review</a></div>
    </div>
  </section>
  <section class="section"><div class="section-heading"><h2>Vouchers</h2></div>
    ${offers.data?.length ? `<div class="two-column">${offers.data.map(offer => voucherCard(offer)).join("")}</div>`
      : '<p class="notice">No vouchers are available for this shop.</p>'}
  </section>
  <section id="shop-reviews" class="section"><h2>Shop reviews</h2></section>`, version);
  const reviews = await api("/blog/of/shop?shopId=" + id);
  if (version !== state.routeVersion) return;
  document.querySelector("#shop-reviews").insertAdjacentHTML("beforeend", reviews.data?.length
    ? `<div class="cards gap">${reviews.data.map(reviewCard).join("")}</div>`
    : '<p class="notice">This shop has no reviews yet.</p>');
}

async function voucherDetail(id, version) {
  const { data: voucher } = await api("/voucher/detail/" + id, { auth: false });
  show(`<section class="narrow stack"><a class="back" href="#shop/${voucher.shopId}">← Back to shop</a>
    <h1 class="order-header">Voucher details</h1>${voucherCard(voucher, false)}</section>`, version);
}

function reviewCard(post) {
  return `<article class="card"><a href="#review/${post.id}">
    ${post.images ? `<img src="${imagePath(post.images)}" alt="" loading="lazy">` : ""}
    <div class="card-content"><h3>${escapeHtml(post.title)}</h3>
      <div class="meta">${post.name ? escapeHtml(post.name) + " · " : ""}${post.liked || 0} likes · ${post.comments || 0} comments</div></div>
  </a></article>`;
}

async function reviews(version) {
  show(`<div class="section-heading"><h1>Reviews</h1><a class="button" href="#write">Write a review</a></div>
    <div class="filters" aria-label="Review feed">
      <button class="chip" data-action="feed" data-id="hot" aria-pressed="${state.feed === "hot"}">Popular</button>
      <button class="chip" data-action="feed" data-id="following" aria-pressed="${state.feed === "following"}">Following</button>
    </div>
    <div id="review-results" class="cards gap"></div><div id="review-next" class="gap"></div>`, version);
  await addReviews(state.feed === "following" ? Date.now() : 1, 0, version);
}

async function addReviews(cursor, offset, version = state.routeVersion) {
  const following = state.feed === "following";
  const result = await api(following ? `/blog/of/follow?lastId=${cursor}&offset=${offset}` : `/blog/hot?current=${cursor}`);
  if (version !== state.routeVersion) return;
  const posts = following ? result.data?.list || [] : result.data || [];
  const region = document.querySelector("#review-results");
  region.insertAdjacentHTML("beforeend", posts.map(reviewCard).join(""));
  const hasMore = following ? posts.length === 2 : posts.length === 10;
  document.querySelector("#review-next").innerHTML = hasMore
    ? `<button class="button secondary" data-action="more-reviews" data-id="${following ? result.data.minTime : Number(cursor) + 1}" data-offset="${following ? result.data.offset : 0}">Load more reviews</button>`
    : !region.childElementCount ? '<p class="notice">No reviews in this feed yet.</p>' : "";
}

async function reviewDetail(id, version) {
  const [post, comments, likes] = await Promise.all([
    api("/blog/" + id), api("/blog-comments/" + id, { auth: false }), api("/blog/likes/" + id),
  ]);
  const item = post.data;
  show(`<article class="narrow stack">
    <a class="back" href="#reviews">← Reviews</a>
    <header class="stack"><h1 class="order-header">${escapeHtml(item.title)}</h1>
      <div class="meta"><a class="member" href="#member/${item.userId}">${escapeHtml(item.name)}</a>
        <a href="#shop/${item.shopId}">View shop</a></div></header>
    ${item.images ? `<img class="review-image" src="${imagePath(item.images)}" alt="Photo attached to the review">` : ""}
    <p class="review-body">${escapeHtml(item.content)}</p>
    <div class="actions"><button class="button secondary" data-action="like" data-id="${id}" aria-pressed="${!!item.isLike}">
      ${item.isLike ? "Unlike" : "Like"} · ${item.liked || 0}</button>
      ${likes.data?.length ? `<span class="muted">Liked by ${escapeHtml(likes.data.map(member => member.nickName).join(", "))}</span>` : ""}</div>
    <section class="panel stack"><h2>Comments ${comments.total ? `(${comments.total})` : ""}</h2>
      <ul id="comments-results" class="review-list">${commentsMarkup(comments.data || [])}</ul>
      ${comments.total > 20 ? `<button class="button secondary" data-action="more-comments" data-id="${id}" data-page="2">Load more comments</button>` : ""}
      ${state.user ? `<form id="comment-form" data-id="${id}" class="stack"><label>Your comment
        <textarea name="content" maxlength="255" required></textarea></label>
        <div><button class="button">Post comment</button></div></form>`
        : `<button class="button secondary" data-action="sign-in-for-review" data-id="${id}">Sign in to comment</button>`}
    </section>
  </article>`, version);
}

function commentsMarkup(comments) {
  return comments.map(comment => `<li><strong>${escapeHtml(comment.name)}</strong>
    <p class="review-body">${escapeHtml(comment.content)}</p></li>`).join("");
}

async function writeReview(shopId, version) {
  if (!requireMember("write" + (shopId ? "/" + shopId : ""))) return;
  const { data: shops } = shopId ? { data: [(await api("/shop/" + shopId, { auth: false })).data] }
    : await api("/shop/of/name", { auth: false });
  show(`<section class="narrow"><a class="back" href="#reviews">← Reviews</a>
    <div class="panel stack"><h1 class="order-header">Write a review</h1>
    <form id="review-form" class="stack">
      <label>Shop<select name="shopId" required>${shops.map(shop => `<option value="${shop.id}">${escapeHtml(shop.name)}</option>`).join("")}</select></label>
      <label>Title<input name="title" maxlength="255" required></label>
      <label>Review<textarea name="content" maxlength="2048" required></textarea></label>
      <label>Photo (optional)<input name="image" type="file" accept="image/jpeg,image/png"></label>
      <div><button class="button">Publish review</button></div>
    </form></div>
  </section>`, version);
}

async function memberPage(id, version) {
  const { data: member } = await api("/user/" + id, { auth: false });
  if (!member) throw new Error("Member not found.");
  const own = state.user?.id === member.id;
  const [posted, follows, common] = await Promise.all([
    api("/blog/of/user?id=" + id, { auth: false }),
    state.user && !own ? api("/follow/or/not/" + id) : {},
    state.user && !own ? api("/follow/common/" + id) : {},
  ]);
  show(`<section><a class="back" href="#reviews">← Reviews</a>
    <div class="section-heading"><h1>${escapeHtml(member.nickName)}</h1>
      ${!own ? `<button class="button ${follows.data ? "secondary" : ""}" data-action="follow" data-id="${id}" data-follow="${!follows.data}">
        ${follows.data ? "Unfollow" : "Follow"}</button>` : ""}</div>
    ${common.data?.length ? `<p class="muted">You both follow ${escapeHtml(common.data.map(value => value.nickName).join(", "))}.</p>` : ""}
    <div class="cards gap">${(posted.data || []).map(reviewCard).join("")}</div>
  </section>`, version);
}

function authForm(mode, version) {
  const reset = mode === "reset";
  const password = mode !== "code";
  show(`<section class="narrow"><div class="panel">
    <div class="auth-heading"><h1>${reset ? "Reset password" : "Sign in"}</h1>
    <p class="muted">${state.demo ? "Use a demo account to explore reviews and reserve vouchers." : "Sign in to manage your vouchers and reviews."}</p></div>
    <div class="filters auth-options" aria-label="Sign-in method">
      <a class="chip" href="#login/password" aria-pressed="${mode === "password"}">Password</a>
      <a class="chip" href="#login/code" aria-pressed="${mode === "code"}">Verification code</a>
    </div>
    <form id="login-form" class="stack" data-mode="${mode}">
      <label>Phone number<input name="phone" type="tel" inputmode="tel" autocomplete="username" required></label>
      ${mode !== "password" ? `<label>Verification code<input name="code" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" required></label>
        <div><button class="button secondary" type="button" data-action="send-code">Request code</button></div>` : ""}
      ${password ? `<label>${reset ? "New password" : "Password"}<input name="password" type="password"
        autocomplete="${reset ? "new-password" : "current-password"}" ${reset ? 'minlength="12"' : ""} maxlength="72" required></label>` : ""}
      <div id="login-status" class="form-status" role="status"></div>
      <div class="actions"><button class="button">${reset ? "Set password" : "Sign in"}</button>
        ${state.demo && !reset ? '<button type="button" class="button secondary" data-action="demo">Use demo account</button>' : ""}</div>
    </form>
    ${password && !reset ? '<p class="gap"><a href="#login/reset">Forgot your password?</a></p>' : ""}
    ${state.demo && mode !== "password" ? '<p class="muted gap">Local demo numbers start with 55501. The verification code appears here after requesting it.</p>' : ""}
  </div></section>`, version);
}

async function finishLogin(body) {
  state.token = (await api("/user/login", { method: "POST", body, auth: false })).data;
  sessionStorage.setItem("local-service.session", state.token);
  state.user = (await api("/user/me")).data;
  const next = state.next || "explore";
  state.next = null;
  go(next);
  notify("Signed in as " + state.user.nickName + ".");
}

async function profile(version) {
  if (!requireMember("profile")) return;
  const result = await api("/user/sign/count", { method: "POST" });
  show(`<section class="narrow stack">
    <h1 class="order-header">Your profile</h1>
    <div class="panel stack"><form id="profile-form" class="stack">
      <label>Display name<input name="nickName" value="${escapeHtml(state.user.nickName)}" maxlength="32" required></label>
      <div><button class="button">Save display name</button></div></form></div>
    <div class="panel stack"><h2>Daily check-in</h2>
      <p>Current streak: <strong>${result.data}</strong> ${result.data === 1 ? "day" : "days"}</p>
      <div><button class="button secondary" data-action="check-in">Check in today</button></div></div>
    <div class="actions"><a class="button secondary" href="#member/${state.user.id}">View your reviews</a>
      <button class="button secondary danger" data-action="sign-out">Sign out</button></div>
  </section>`, version);
}

function orderBadge(status) {
  return `<span class="tag ${status === "Pending" ? "pending" : status === "Rejected" ? "rejected" : ""}">${escapeHtml(status)}</span>`;
}

function parseOrderPage(value) {
  const page = Number(value);
  return Number.isInteger(page) && page >= 1 && page <= 2147483647 ? page : 1;
}

function ordersPath(page) {
  return page === 1 ? "orders" : `orders/${page}`;
}

function orderPager(page, totalPages) {
  if (totalPages === 1) return "";
  return `<nav class="order-pagination actions" aria-label="Order pages">
    ${page > 1 ? `<a class="button secondary" rel="prev" href="#${ordersPath(page - 1)}">Previous page</a>` : ""}
    <span class="muted">Page ${page} of ${totalPages}</span>
    ${page < totalPages ? `<a class="button secondary" rel="next" href="#${ordersPath(page + 1)}">Next page</a>` : ""}
  </nav>`;
}

async function orders(page, version) {
  if (!requireMember(ordersPath(page))) return;
  const result = await api(`/voucher-order/mine?current=${page}`);
  if (version !== state.routeVersion) return;
  const totalPages = Math.max(1, Math.ceil(result.total / ordersPerPage));
  if (page > totalPages) {
    location.replace(`#${ordersPath(totalPages)}`);
    return;
  }

  const recent = page === 1 ? await Promise.all(state.pending.map(id =>
    api("/voucher-order/" + id).then(value => value.data).catch(() => null))) : [];
  if (version !== state.routeVersion) return;
  const reservations = recent.filter(item => item && item.status !== "Confirmed");
  if (page === 1 && state.user) rememberPending(reservations.map(item => item.id));
  const items = [...reservations, ...(result.data || [])];
  show(`<section class="narrow stack"><h1 class="order-header">Your orders</h1>
    ${items.length ? items.map(item => `<a class="panel split" href="#order/${escapeHtml(item.id)}/${page}">
      <strong>${escapeHtml(item.title)}</strong>${orderBadge(item.status)}</a>`).join("")
      : '<p class="notice">You have no orders yet. Explore shops to find a voucher.</p>'}
    ${orderPager(page, totalPages)}
    <div><a class="button secondary" href="#explore">Explore shops</a></div></section>`, version);
}

async function orderDetail(id, fromPage, version, remaining = 10) {
  if (!requireMember(`order/${id}/${fromPage}`)) return;
  if (!/^\d+$/.test(id)) throw new Error("Order not found.");
  const { data: order } = await api("/voucher-order/" + id);
  if (version !== state.routeVersion) return;
  show(`<section class="narrow stack"><a class="back" href="#${ordersPath(fromPage)}">← Your orders</a>
    <div class="panel stack"><div class="split"><h1 class="order-header">${escapeHtml(order.title)}</h1>
      ${orderBadge(order.status)}</div><p class="muted order-id">Order ${escapeHtml(order.id)}</p>
      <p>${order.status === "Pending" ? "Your reservation is waiting to be recorded."
        : order.status === "Confirmed" ? "Your voucher order has been recorded."
          : "The reservation did not complete. You can try again if the sale is still open."}</p>
      ${order.createdAt ? `<p class="muted">${escapeHtml(dateLabel(order.createdAt))}</p>` : ""}
      ${order.status === "Pending" ? '<div><button class="button secondary" data-action="refresh">Refresh status</button></div>' : ""}
    </div></section>`, version);
  if (order.status === "Pending" && remaining > 0) {
    setTimeout(() => {
      if (version === state.routeVersion) {
        orderDetail(id, fromPage, version, remaining - 1).catch(error => notify(error.message, true));
      }
    }, 1400);
  } else if (order.status === "Confirmed") {
    rememberPending(state.pending.filter(existing => existing !== order.id));
  }
}

async function render() {
  const { page, detail, fromPage } = route();
  const version = ++state.routeVersion;
  drawNav();
  show('<p class="notice" role="status">Loading…</p>', version);
  try {
    if (page === "shop") await shopDetail(detail, version);
    else if (page === "voucher") await voucherDetail(detail, version);
    else if (page === "reviews") await reviews(version);
    else if (page === "review") await reviewDetail(detail, version);
    else if (page === "write") await writeReview(detail, version);
    else if (page === "member") await memberPage(detail, version);
    else if (page === "login") authForm(["code", "reset"].includes(detail) ? detail : "password", version);
    else if (page === "profile") await profile(version);
    else if (page === "orders") await orders(parseOrderPage(detail), version);
    else if (page === "order") await orderDetail(detail, parseOrderPage(fromPage), version);
    else await explore(version);
  } catch (error) {
    show(`<div class="panel stack"><p class="error" role="alert">${escapeHtml(error.message)}</p>
      <div><a class="button secondary" href="#explore">Explore shops</a></div></div>`, version);
  }
}

const actions = {
  category({ id }) {
    state.filters.type = id;
    render();
  },
  nearby() {
    state.filters.nearby = !state.filters.nearby;
    state.filters.name = "";
    render();
  },
  "more-shops"({ id }) { return addShops(Number(id)); },
  feed({ id }) {
    if (id === "following" && !requireMember("reviews")) return;
    state.feed = id;
    render();
  },
  "more-reviews"({ id, offset }) { return addReviews(Number(id), Number(offset)); },
  async "more-comments"({ id, page }, button) {
    const result = await api(`/blog-comments/${id}?current=${page}`, { auth: false });
    document.querySelector("#comments-results").insertAdjacentHTML("beforeend", commentsMarkup(result.data));
    if (Number(page) * 20 >= result.total) button.remove();
    else button.dataset.page = Number(page) + 1;
  },
  async like({ id }) {
    if (!requireMember("review/" + id)) return;
    await api("/blog/like/" + id, { method: "PUT" });
    await render();
  },
  async follow({ id, follow }) {
    if (!requireMember("member/" + id)) return;
    await api(`/follow/${id}/${follow}`, { method: "PUT" });
    await render();
  },
  "sign-in-for-review"({ id }) { requireMember("review/" + id); },
  reserve({ id }) { return orderVoucher("seckill", id); },
  claim({ id }) { return orderVoucher("claim", id); },
  refresh() { return render(); },
  async "check-in"() {
    await api("/user/sign", { method: "POST" });
    await render();
    notify("Checked in for today.");
  },
  async "sign-out"() {
    await api("/user/logout", { method: "POST" });
    forgetSession();
    state.feed = "hot";
    go("explore");
    notify("Signed out.");
  },
  async "send-code"() {
    const form = document.querySelector("#login-form");
    const phone = form.elements.phone.value.trim();
    const result = await api("/user/code?phone=" + encodeURIComponent(phone), { method: "POST", auth: false });
    showAuthStatus(result.data?.demoCode ? "Demo code: " + result.data.demoCode : "Verification code requested.");
  },
  demo() { return finishLogin({ phone: "55501001", password: "LocalDemo2026!" }); },
};

async function orderVoucher(kind, id) {
  const view = location.hash.slice(1) || "explore";
  if (!requireMember(view)) return;
  const response = await api(`/voucher-order/${kind}/${id}`, { method: "POST" });
  if (kind === "seckill") rememberPending([...state.pending, response.data]);
  go("order/" + response.data);
}

function showAuthStatus(message, error = false) {
  const element = document.querySelector("#login-status");
  if (!element) {
    notify(message, error);
    return;
  }
  element.textContent = message;
  element.classList.toggle("error", error);
}

const forms = {
  "search-form"(form, data) {
    state.filters.name = data.get("name").trim();
    if (state.filters.name) state.filters.nearby = false;
    return render();
  },
  async "login-form"(form, data) {
    const formData = { phone: data.get("phone").trim(), code: data.get("code"), password: data.get("password") };
    if (form.dataset.mode === "reset") {
      await api("/user/password/reset", { method: "POST", body: formData, auth: false });
      go("login/password");
      notify("Password saved. Sign in with your new password.");
    } else {
      await finishLogin(formData);
    }
  },
  async "comment-form"(form, data) {
    await api("/blog-comments/" + form.dataset.id, { method: "POST", body: { content: data.get("content") } });
    await render();
    notify("Comment posted.");
  },
  async "profile-form"(form, data) {
    state.user = (await api("/user/me", { method: "PUT", body: { nickName: data.get("nickName") } })).data;
    await render();
    notify("Profile saved.");
  },
  async "review-form"(form, data) {
    let images = "";
    const photo = data.get("image");
    if (photo?.size) {
      const upload = new FormData();
      upload.set("file", photo);
      images = (await api("/upload/blog", { method: "POST", body: upload })).data;
    }
    const result = await api("/blog", { method: "POST", body: {
      shopId: Number(data.get("shopId")), title: data.get("title"), content: data.get("content"), images,
    } });
    go("review/" + result.data);
    notify("Review published.");
  },
};

document.addEventListener("click", async event => {
  if (event.target.matches(".skip")) {
    event.preventDefault();
    main.focus();
    return;
  }
  const button = event.target.closest("button[data-action]");
  if (!button) return;
  button.disabled = true;
  try {
    await actions[button.dataset.action](button.dataset, button);
  } catch (error) {
    if (route().page === "login") showAuthStatus(error.message, true);
    else notify(error.message, true);
  } finally {
    button.disabled = false;
  }
});

document.addEventListener("submit", async event => {
  const form = event.target;
  if (!forms[form.id]) return;
  event.preventDefault();
  const button = form.querySelector("button:not([type=button])");
  if (button) button.disabled = true;
  try {
    await forms[form.id](form, new FormData(form));
  } catch (error) {
    if (form.id === "login-form") showAuthStatus(error.message, true);
    else notify(error.message, true);
  } finally {
    if (button) button.disabled = false;
  }
});

window.addEventListener("hashchange", render);

async function initialize() {
  try {
    const [configuration, categories] = await Promise.all([
      api("/user/demo", { auth: false }), api("/shop-type/list", { auth: false }),
    ]);
    state.demo = !!configuration.data?.enabled;
    state.categories = categories.data || [];
    if (state.token) {
      try {
        state.user = (await api("/user/me")).data;
      } catch {
        forgetSession();
      }
    }
    render();
  } catch (error) {
    main.innerHTML = `<p class="error" role="alert">${escapeHtml(error.message)}</p>`;
  }
}

initialize();
