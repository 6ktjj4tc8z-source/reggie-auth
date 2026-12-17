package com.shiguang.takeout.controller;

import com.shiguang.takeout.common.Result;
import com.shiguang.takeout.entity.Employee;
import com.shiguang.takeout.service.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理端账号创建接口
 *
 * 这就是管理端的「注册」入口：由已登录的管理员在后台新增一个员工账号。
 * 和用户端的自助注册不同 —— 管理端不允许自己注册自己，
 * 只能由已有管理员开通，这是权限上的基本要求。
 *
 * 这个接口需要令牌（不在 excludePathPatterns 里），
 * 所以它也顺带演示了「带令牌才能调用受保护接口」。
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    /**
     * 新增员工账号
     *
     * 请求体示例：
     * {
     *   "username": "wangwu",
     *   "password": "123456",
     *   "name": "王五",
     *   "phone": "13800000002",
     *   "role": "EMPLOYEE"
     * }
     */
    @PostMapping("/employee")
    public Result<Void> save(@RequestBody Employee employee) {
        employeeService.save(employee);
        return Result.success("账号创建成功", null);
    }
    /**
     * 按编号查账号：GET /admin/employee/{id}
     *
     * 对应课堂练习的 5 处填空：
     *   ① 类上的 @RestController（本类头部已有）
     *   ② 方法上的 @GetMapping("/employee/{id}")
     *   ③ 参数上的 @PathVariable
     *   ④ 返回 Result.success(employeeService.getById(id))
     *   ⑤ XML 中 where id = #{id}（EmployeeMapper.xml 已有）
     *
     * 验收：
     *   /admin/employee/3   → code=200，data 里是 wangwu
     *   /admin/employee/999 → code=200，data=null（不是 500）
     *   不带 token          → code=401（拦截器统一处理）
     */
    @GetMapping("/employee/{id}")
    public Result<Employee> getById(@PathVariable Long id) {
        return Result.success(employeeService.getById(id));
    }

    /**
     * 按条件查账号列表：GET /admin/employees?name=&status=
     *
     * 两个参数都是可选的（required = false）：
     *   - name：按姓名模糊查询，支持中文/英文片段
     *   - status：按账号状态精确查询，1 启用 / 0 停用
     *   - 都不传：查出全部账号（对应课堂上的「既要能按条件筛，也要能全查」）
     *
     * 验收示例：
     *   /admin/employees                  → 全部账号
     *   /admin/employees?name=王           → 姓名含「王」的账号
     *   /admin/employees?status=0          → 已停用的账号
     *   /admin/employees?name=张&status=1  → 姓名含「张」且启用的账号
     *   不带 token                         → code=401（拦截器统一处理）
     */
    @GetMapping("/employees")
    public Result<List<Employee>> list(@RequestParam(required = false) String name,
                                       @RequestParam(required = false) Integer status) {
        return Result.success(employeeService.list(name, status));
    }

    /**
     * 批量停用账号：PUT /admin/employees/disable
     *
     * 请求体是一个 id 数组，一次把多个账号的 status 置为 0（停用）：
     *   [3, 4, 5]
     *
     * 三个教学要点：
     *   ① 用 @PutMapping 表示「修改资源状态」，而不是新增（POST）或查询（GET）
     *   ② 用 @RequestBody 接收 JSON 数组，Spring 自动反序列化成 List<Long>
     *   ③ 返回值用 data 携带「实际停用条数」，前端可据此提示用户
     *
     * 验收示例：
     *   PUT /admin/employees/disable   body=[3,4]  → code=200，data=2
     *   空数组 []                                  → code=4001「请选择要停用的账号」
     *   不带 token                                 → code=401（拦截器统一处理）
     */
    @PutMapping("/employees/disable")
    public Result<Integer> disable(@RequestBody List<Long> ids) {
        return Result.success("批量停用成功", employeeService.disableBatch(ids));
    }

}
