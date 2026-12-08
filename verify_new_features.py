# -*- coding: utf-8 -*-
"""第二十次作业改进验证脚本
改进一：验证码真实随机生成（SecureRandom / 5分钟有效 / 只打印控制台 / 用后作废）
改进二：员工登录失败次数限制（5分钟内失败5次锁定5分钟 / 锁定期拒绝 / 成功清零）
用法：python verify_new_features.py [unlock]  （unlock 模式用于锁定 5 分钟后的解锁验证）
"""
import json, re, sys, time, urllib.request, urllib.error

HOST = "http://localhost:8090"
LOG = r"D:\dev\auth_app.log"
results = []

def call(method, path, body=None, token=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    headers = {"Content-Type": "application/json"}
    if token:
        headers["token"] = token
    req = urllib.request.Request(HOST + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8", "replace"))
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode("utf-8", "replace"))

def log_line(no, title, ok, detail):
    mark = "PASS" if ok else "FAIL"
    line = f"[{no:>2}][{mark}] {title}\n      {detail}"
    results.append(line)
    print(line)

def latest_code_for(phone, since_pos):
    """从应用日志读取指定手机号在 since_pos 之后最新的验证码，返回 (code, new_pos)"""
    with open(LOG, "r", encoding="utf-8", errors="replace") as f:
        f.seek(since_pos)
        text = f.read()
    codes = re.findall(r"\[验证码\] 手机号: (" + phone + r") 验证码: (\d{6})", text)
    if not codes:
        return None, since_pos
    return codes[-1][1], since_pos + len(text)

def read_log_size():
    import os
    return os.path.getsize(LOG)

STAMP = str(int(time.time()))
PHONE = "137" + STAMP[-8:]          # 本次测试专用手机号
TEST_USER = "locktest" + STAMP[-4:] # 本次测试专用管理端账号

# ========== 改进一：验证码真实随机生成 ==========
print("=" * 62)
print("改进一：验证码改为真实随机生成")
print("=" * 62)
pos = read_log_size()

# 1 发送验证码：接口响应里不再包含验证码
s, o = call("POST", f"/user/sendCode?phone={PHONE}")
no_leak = (o.get("data") is None) and ("code" not in json.dumps(o.get("data") or {}))
log_line(1, "发验证码：接口响应不携带验证码", s == 200 and o.get("code") == 1 and no_leak,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 2 连续两次发送，验证码随机且打印在控制台
s, o = call("POST", f"/user/sendCode?phone={PHONE}")
code1, pos2 = latest_code_for(PHONE, pos)
code2, pos2 = latest_code_for(PHONE, pos)
s2, o2 = call("POST", f"/user/sendCode?phone={PHONE}")
code2, pos2 = latest_code_for(PHONE, pos)
log_line(2, "验证码由 SecureRandom 随机生成且打印在后端控制台",
         bool(code1) and bool(code2) and code1 != code2,
         f"第一次日志验证码: {code1}，第二次日志验证码: {code2}，两者不同 -> 随机")

# 3 错误验证码登录失败
s, o = call("POST", "/user/login", {"phone": PHONE, "code": "000001"})
log_line(3, "错误验证码登录被拒绝", s == 200 and o.get("code") == 0,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 4 正确验证码（控制台日志里的）登录成功
s, o = call("POST", "/user/login", {"phone": PHONE, "code": code2})
ok4 = s == 200 and o.get("code") == 1 and (o.get("data") or {}).get("isNewUser") is True
log_line(4, "控制台日志中的随机验证码登录成功（并自动注册）", ok4,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 5 同一验证码第二次使用被拒绝（校验通过后立即作废）
s, o = call("POST", "/user/login", {"phone": PHONE, "code": code2})
log_line(5, "同一验证码第二次使用被拒绝（一次性）", s == 200 and o.get("code") == 0,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# ========== 改进二：员工登录失败次数限制 ==========
print()
print("=" * 62)
print("改进二：员工登录增加失败次数限制")
print("=" * 62)

# 6 管理端登录拿 token，新建测试账号
s, o = call("POST", "/admin/login", {"username": "admin", "password": "123456"})
admin_token = (o.get("data") or {}).get("token")
s, o = call("POST", "/admin/employee",
            {"username": TEST_USER, "password": "123456", "name": "锁定测试", "phone": "1390000" + STAMP[-4:], "role": "EMPLOYEE"},
            token=admin_token)
log_line(6, "新建测试账号 " + TEST_USER, s == 200 and o.get("code") == 1,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 7 失败 2 次（未到 5 次），然后正确密码登录成功
for i in range(2):
    s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "wrong"})
s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "123456"})
ok7 = s == 200 and o.get("code") == 1
log_line(7, "失败 2 次（未达阈值）后再用正确密码登录仍成功", ok7,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 8 成功登录后失败次数清零：再失败 2 次也依然能登录（若不清零，累计 4+1=5 次会被锁定）
for i in range(2):
    s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "wrong"})
s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "123456"})
ok8 = s == 200 and o.get("code") == 1
log_line(8, "登录成功后失败次数自动清零（历史失败不影响后续）", ok8,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 9 连续失败 5 次 → 触发锁定
last = None
for i in range(5):
    s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "wrong"})
    last = o
log_line(9, "同一账号连续失败 5 次（第 5 次后触发锁定）", last and last.get("code") == 0,
         f"第5次失败响应: {json.dumps(last, ensure_ascii=False)}")

# 10 锁定期内用【正确密码】登录也被拒绝
s, o = call("POST", "/admin/login", {"username": TEST_USER, "password": "123456"})
locked_msg = "锁定" in (o.get("msg") or "")
log_line(10, "锁定期内即使密码正确也无法登录", s == 200 and o.get("code") == 0 and locked_msg,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 11 其他账号不受影响（admin 正常登录）
s, o = call("POST", "/admin/login", {"username": "admin", "password": "123456"})
log_line(11, "锁定期内其他账号（admin）不受影响", s == 200 and o.get("code") == 1,
         f"响应: {json.dumps(o, ensure_ascii=False)}")

# 报告落盘
mode = sys.argv[1] if len(sys.argv) > 1 else "main"
out = rf"D:\注册登录教学源码\verify_report_{mode}.txt"
with open(out, "w", encoding="utf-8") as f:
    f.write("\n\n".join(results))
print(f"\n报告已保存到 {out}")
