package com.shiguang.takeout;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 注册与登录功能教学示例 —— 启动类
 *
 * 只包含认证相关的代码：登录、注册、令牌签发、令牌校验。
 * 没有菜品、订单、购物车等业务，方便专注理解认证链路。
 */
@SpringBootApplication
@MapperScan("com.shiguang.takeout.mapper")
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
        System.out.println("""

                ============================================================
                  auth-demo started successfully
                  Base URL : http://localhost:8090

                  Admin login : POST /admin/login
                                {"username":"admin","password":"123456"}
                  User  login : POST /user/sendCode?phone=手机号 后
                                查看 [验证码] 日志获取随机验证码再 POST /user/login
                  Test file   : api.http
                ============================================================
                """);
    }
}
