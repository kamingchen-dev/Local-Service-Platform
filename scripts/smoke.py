#!/usr/bin/env python3
"""Run the browser app's business APIs against an isolated Docker demo."""
import argparse
import json
import secrets
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlparse
from urllib.request import Request, urlopen

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("url", nargs="?", default="http://127.0.0.1:8081")
args = parser.parse_args()
base = args.url.rstrip("/")
if urlparse(base).hostname not in {"127.0.0.1", "localhost", "::1"}:
    parser.error("Use a local demo instance. This test creates sample accounts, reviews and orders.")


def call(path, *, method="GET", body=None, token=None, expected_error=None, envelope=False):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = Request(base + path, headers=headers, method=method, data=json.dumps(body).encode() if body else None)
    with urlopen(request, timeout=12) as response:
        result = json.load(response)
    if expected_error:
        assert not result["success"] and expected_error in result["errorMsg"], (path, result)
    else:
        assert result["success"], (path, result)
    return result if envelope else result.get("data")


def sign_in(phone, password=None, code=None):
    return call("/user/login", method="POST", body={"phone": phone, "password": password, "code": code})


def demo_code(phone):
    return call("/user/code?" + urlencode({"phone": phone}), method="POST")["demoCode"]


def confirmed(order_id, token):
    assert isinstance(order_id, str) and order_id.isdecimal(), order_id
    deadline = time.monotonic() + 12
    while time.monotonic() < deadline:
        order = call(f"/voucher-order/{order_id}", token=token)
        if order["status"] == "Confirmed":
            return
        assert order["status"] == "Pending", order
        time.sleep(0.25)
    raise AssertionError(f"Order {order_id} did not reach MySQL")


deadline = time.monotonic() + 80
while True:
    try:
        if call("/user/demo")["enabled"]:
            break
        raise AssertionError("This check requires the isolated demo.")
    except (URLError, TimeoutError):
        if time.monotonic() > deadline:
            raise
        time.sleep(1)

with urlopen(base + "/", timeout=8) as homepage:
    assert '<html lang="en">' in homepage.read().decode()
with urlopen(base + "/app.js", timeout=8) as script:
    assert "Reserve voucher" in script.read().decode()

phone_a = f"55501{secrets.randbelow(450) + 50:03d}"
phone_b = f"55501{secrets.randbelow(450) + 500:03d}"
password = "DemoSmoke" + secrets.token_hex(6) + "!"
call("/user/password/reset", method="POST",
     body={"phone": phone_a, "code": demo_code(phone_a), "password": password})
a = sign_in(phone_a, password=password)
b = sign_in(phone_b, code=demo_code(phone_b))
me_a, me_b = call("/user/me", token=a), call("/user/me", token=b)
manager = sign_in("55501002", password="LocalDemo2026!")
assert me_a["id"] != me_b["id"]
print("PASS demo code, password reset, password login and JWT identity")

categories = call("/shop-type/list")
assert {x["name"] for x in categories} >= {"Restaurants", "Coffee"}
assert call("/shop/of/name?name=Harbour&typeId=1")[0]["name"] == "Harbour Table"
nearby = call("/shop/of/type?typeId=1&current=1&x=114.1577&y=22.2819")
assert nearby[0]["name"] == "Harbour Table" and "distance" in nearby[0]
shop = call("/shop/1")
try:
    call("/shop", method="PUT", body={"id": 1, "address": "Unavailable"}, token=a)
except HTTPError as error:
    assert error.code == 403
else:
    raise AssertionError("A member was allowed to edit a shop")
new_address = "18 Harbour Walk, Central (verification)"
call("/shop", method="PUT", body={"id": 1, "address": new_address}, token=manager)
assert call("/shop/1")["address"] == new_address
call("/shop", method="PUT", body={"id": 1, "address": shop["address"]}, token=manager)
assert call("/shop/1")["address"] == shop["address"]
call("/shop/999999999", expected_error="Shop not found")
print("PASS name search, categories, GEO search, shop detail, invalidation and manager access")

regular = call("/voucher/detail/2")
assert regular["type"] == 0
assert call("/voucher/detail/2")["id"] == regular["id"]
claim = call("/voucher-order/claim/2", method="POST", token=a)
confirmed(claim, a)

start = datetime.now(timezone.utc).replace(tzinfo=None, microsecond=0)
sale_id = call("/voucher/seckill", method="POST", token=manager, body={
    "shopId": 3, "title": "Verification voucher", "subTitle": "Demo",
    "rules": "A single reservation", "payValue": 300, "actualValue": 500,
    "stock": 2, "beginTime": (start - timedelta(hours=1)).isoformat(),
    "endTime": (start + timedelta(hours=1)).isoformat(),
})
order = call(f"/voucher-order/seckill/{sale_id}", method="POST", token=a)
confirmed(order, a)
call(f"/voucher-order/seckill/{sale_id}", method="POST", token=a, expected_error="already ordered")
second = call(f"/voucher-order/seckill/{sale_id}", method="POST", token=b)
confirmed(second, b)
call(f"/voucher-order/{order}", token=b, expected_error="Order not found")
call(f"/voucher-order/seckill/{sale_id}", method="POST", token=manager, expected_error="out of stock")
assert len(call("/voucher-order/mine", token=a)) >= 2
print("PASS regular claim, Redis reservation, RabbitMQ order persistence, duplicates and sold-out behavior")

for number in range(1, 10):
    voucher_id = call("/voucher", method="POST", token=manager, body={
        "shopId": 3, "title": f"Order history voucher {number}", "subTitle": "Demo",
        "rules": "One claim per member", "payValue": 300, "actualValue": 500,
    })
    call(f"/voucher-order/claim/{voucher_id}", method="POST", token=a)
first_page = call("/voucher-order/mine?current=1", token=a, envelope=True)
second_page = call("/voucher-order/mine?current=2", token=a, envelope=True)
assert first_page["total"] == second_page["total"] == 11
assert len(first_page["data"]) == 10 and len(second_page["data"]) == 1
assert second_page["data"][0]["id"] == claim
assert claim not in {item["id"] for item in first_page["data"]}
print("PASS order history pagination (10 orders on page 1, 1 order on page 2)")

assert call("/user/sign", method="POST", token=a) >= 1
assert call("/user/sign/count", method="POST", token=a) >= 1
call("/user/me", method="PUT", body={"nickName": "Demo Review Member"}, token=a)
assert call("/user/me", token=a)["nickName"] == "Demo Review Member"

call("/follow/3/true", method="PUT", token=a)
call("/follow/3/true", method="PUT", token=b)
assert any(item["id"] == 3 for item in call(f"/follow/common/{me_b['id']}", token=a))
call(f"/follow/{me_b['id']}/true", method="PUT", token=a)
assert call(f"/follow/or/not/{me_b['id']}", token=a)

fixture = (Path(__file__).resolve().parents[1] / "src/main/resources/static/images/morning-kind-cafe.jpg").read_bytes()
boundary = "local-service-smoke-" + secrets.token_hex(8)
multipart = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.jpg\"\r\n"
             "Content-Type: image/jpeg\r\n\r\n").encode() + fixture + f"\r\n--{boundary}--\r\n".encode()
request = Request(base + "/upload/blog", data=multipart, method="POST", headers={
    "Authorization": "Bearer " + b, "Content-Type": "multipart/form-data; boundary=" + boundary,
})
with urlopen(request, timeout=12) as response:
    uploaded = json.load(response)
assert uploaded["success"], uploaded
with urlopen(base + uploaded["data"], timeout=8) as response:
    assert response.headers.get_content_type() == "image/jpeg"
review = call("/blog", method="POST", token=b, body={
    "shopId": 2, "title": "A bright corner for coffee", "content": "Easy to find and a comfortable place for a short break.",
    "images": uploaded["data"],
})
assert any(x["id"] == review for x in call("/blog/of/shop?shopId=2"))
feed = call("/blog/of/follow?lastId=" + str(int(time.time() * 1000) + 1000), token=a)
assert any(x["id"] == review for x in feed["list"])
call(f"/blog/like/{review}", method="PUT", token=a)
assert call(f"/blog/{review}", token=a)["isLike"]
call(f"/blog-comments/{review}", method="POST", token=a, body={"content": "Thanks for sharing this spot."})
assert call(f"/blog-comments/{review}")[0]["content"] == "Thanks for sharing this spot."
call(f"/follow/{me_b['id']}/false", method="PUT", token=a)
assert not call(f"/follow/or/not/{me_b['id']}", token=a)
print("PASS profile, check-in, photo upload, reviews, comments, likes, follows and follower feed")

call("/user/logout", method="POST", token=a)
try:
    call("/user/me", token=a)
except HTTPError as error:
    assert error.code == 401
else:
    raise AssertionError("A signed-out session was still active")
print("PASS logout revokes the session")
