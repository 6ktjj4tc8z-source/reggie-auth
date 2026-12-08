# -*- coding: utf-8 -*-
"""按 README / api.http 的顺序跑完 17 条接口测试，自动传递 token，输出对照期望的结果。
用法：python run_all_tests.py   （需保证 AuthApplication 已启动、MySQL 已启动、库已建好）
每次运行用时间戳生成新账号/新手机号，避免上次残留数据影响结果。
"""
import json, time, urllib.request, urllib.error

HOST = "http://localhost:8090"
STAMP = str(int(time.time()))
NEW_USER = "wangwu" + STAMP          # 每次新建管理端账号，避免"账号已存在"
TEST_PHONE = "139" + STAMP[-8:]      # 每次用新手机号，保证 isNewUser=true
results = []

def call(method, path, body=None, token=None):
    url = HOST + path
    data = None
    headers = {"Content-Type": "application/json"}
    if body is not None:
        data = json.dumps(body).encode("utf-8")
    if token:
        headers["token"] = token
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            raw = resp.read().decode("utf-8", "replace")
            http_status = resp.status
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        http_status = e.code
    except Exception as e:
        return 0, None, f"请求失败: {e}"
    try:
        obj = json.loads(raw)
    except Exception:
        obj = {"raw": raw}
    return http_status, obj, raw

def show(no, title, expect, http_status, obj, raw):
    code = obj.get("code", "?") if isinstance(obj, dict) else "?"
    msg = obj.get("msg", "") if isinstance(obj, dict) else ""
    brief = raw if len(raw) < 160 else raw[:157] + "..."
    line = f"[{no:>2}] {title}\n     期望: {expect}\n     实际: HTTP {http_status} | code={code} msg={msg}\n     {brief}"
    results.append(line)
    print(line)

admin_token = None
user_token = None

# 1 管理端登录（正确）
s, o, r = call("POST", "/admin/login", {"username": "admin", "password": "123456"})
admin_token = (o.get("data") or {}).get("token") if isinstance(o, dict) else None
show(1, "管理端登录-密码正确", "code=1, 返回 token", s, o, r)

# 2 密码错误
s, o, r = call("POST", "/admin/login", {"username": "admin", "password": "wrong"})
show(2, "管理端登录-密码错误", "code=0, msg=账号或密码错误", s, o, r)

# 3 账号不存在
s, o, r = call("POST", "/admin/login", {"username": "notexist", "password": "123456"})
show(3, "管理端登录-账号不存在", "code=0, msg=账号或密码错误(与第2条相同)", s, o, r)

# 4 账号被停用
s, o, r = call("POST", "/admin/login", {"username": "disabled", "password": "123456"})
show(4, "管理端登录-账号停用", "code=0, msg=该账号已被禁用", s, o, r)

# 5 带令牌查 admin/info
s, o, r = call("GET", "/admin/info", token=admin_token)
show(5, "查当前登录人-带令牌", "code=1, 返回 admin 信息", s, o, r)

# 6 不带令牌
s, o, r = call("GET", "/admin/info")
show(6, "查当前登录人-不带令牌", "code=401, msg=登录已失效(HTTP仍200)", s, o, r)

# 7 用假令牌冒充
s, o, r = call("GET", "/admin/info", token="fake-user-token")
show(7, "查当前登录人-用户令牌冒充", "code=401 (双密钥隔离)", s, o, r)

# 8 新增管理端账号（时间戳账号名，保证每次可新建）
s, o, r = call("POST", "/admin/employee", {"username": NEW_USER, "password": "123456", "name": "王五", "phone": "13800000002", "role": "EMPLOYEE"}, token=admin_token)
show(8, "新增管理端账号", "code=1, 创建成功", s, o, r)

# 9 重复新增同一账号
s, o, r = call("POST", "/admin/employee", {"username": NEW_USER, "password": "123456", "name": "王五2", "phone": "13800000003"}, token=admin_token)
show(9, "重复新增同名账号", "code=0, msg=账号已存在", s, o, r)

# 10 改密码-原密码错误
s, o, r = call("PUT", "/admin/password", {"oldPassword": "wrong", "newPassword": "654321"}, token=admin_token)
show(10, "修改密码-原密码错误", "code=0, msg=原密码不正确", s, o, r)

# 11 发验证码（新手机号）
s, o, r = call("POST", f"/user/sendCode?phone={TEST_PHONE}")
show(11, "用户端发验证码", "code=1, 演示环境返回 123456", s, o, r)

# 12 手机号格式错误
s, o, r = call("POST", "/user/sendCode?phone=12345")
show(12, "发验证码-手机号格式错误", "code=0, msg=手机号格式不正确", s, o, r)

# 13 用户登录-首次(自动注册)
s, o, r = call("POST", "/user/login", {"phone": TEST_PHONE, "code": "123456"})
user_token = (o.get("data") or {}).get("token") if isinstance(o, dict) else None
show(13, "用户端登录-首次(自动注册)", "code=1, isNewUser=true", s, o, r)

# 14 用户登录-第二次
s, o, r = call("POST", "/user/login", {"phone": TEST_PHONE, "code": "123456"})
show(14, "用户端登录-第二次", "code=1, isNewUser=false", s, o, r)

# 15 验证码错误
s, o, r = call("POST", "/user/login", {"phone": TEST_PHONE, "code": "000000"})
show(15, "用户端登录-验证码错误", "code=0, msg=验证码不正确", s, o, r)

# 16 带用户令牌查 user/info
s, o, r = call("GET", "/user/info", token=user_token)
show(16, "查当前用户-带用户令牌", "code=1, 返回手机号和昵称", s, o, r)

# 17 用管理端令牌冒充用户端
s, o, r = call("GET", "/user/info", token=admin_token)
show(17, "查当前用户-管理端令牌冒充", "code=401 (双密钥隔离)", s, o, r)

with open(r"D:\注册登录教学源码\test_report.txt", "w", encoding="utf-8") as f:
    f.write("\n\n".join(results))
print("\n报告已保存到 test_report.txt")
