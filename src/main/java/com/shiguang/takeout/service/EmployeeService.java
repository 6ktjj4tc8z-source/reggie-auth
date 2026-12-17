package com.shiguang.takeout.service;

import com.shiguang.takeout.common.BusinessException;
import com.shiguang.takeout.common.JwtUtil;
import com.shiguang.takeout.dto.AdminLoginDTO;
import com.shiguang.takeout.dto.PasswordDTO;
import com.shiguang.takeout.entity.Employee;
import com.shiguang.takeout.mapper.EmployeeMapper;
import com.shiguang.takeout.vo.AdminLoginVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 管理端账号业务：登录、新增账号、改密码
 */
@Service
@RequiredArgsConstructor
public class EmployeeService {

    /** 新增账号时的默认密码 */
    private static final String DEFAULT_PASSWORD = "123456";

    private final EmployeeMapper employeeMapper;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    /** 登录失败次数限制：5 分钟内失败 5 次锁定 5 分钟（第二十次作业改进二） */
    private final LoginAttemptService loginAttemptService;

    /**
     * 登录：五道关卡，缺一不可
     *
     * ⓪ 处于锁定期吗（5 分钟内连续失败 5 次触发锁定）
     * ① 账号存在吗
     * ② 密码对得上吗
     * ③ 账号被停用了吗
     * ④ 签发令牌
     *
     * 注意 ① 和 ② 的报错文案完全一样 —— 这是刻意的。
     * 如果 ① 提示「账号不存在」、② 提示「密码错误」，攻击者就能靠报错差异
     * 一个个试出哪些账号是真实存在的（这叫「账号枚举」）。
     */
    public AdminLoginVO login(AdminLoginDTO dto) {
        String username = dto.getUsername().trim();

        // ⓪ 失败次数限制：锁定期内直接拒绝，即使密码正确也进不来
        long remainMs = loginAttemptService.lockedRemainMs(username);
        if (remainMs > 0) {
            long remainMin = (remainMs + 59_999) / 60_000; // 剩余时间向上取整为分钟
            throw new BusinessException("失败次数过多，账号已锁定，请约 " + remainMin + " 分钟后再试");
        }

        // ① 查账号
        Employee employee = employeeMapper.getByUsername(username);
        if (employee == null) {
            // 记录一次失败：防止拿不存在的账号无限试探
            loginAttemptService.recordFail(username);
            throw new BusinessException("账号或密码错误");
        }

        // ② 校验密码：不是解密比对，而是把明文再算一遍哈希，比较结果
        if (!passwordEncoder.matches(dto.getPassword(), employee.getPassword())) {
            // 记录一次失败：5 分钟窗口内累计满 5 次触发锁定
            loginAttemptService.recordFail(username);
            throw new BusinessException("账号或密码错误");
        }

        // ③ 校验状态：密码对了，但账号可能已被管理员停用
        if (employee.getStatus() != null && employee.getStatus() == 0) {
            throw new BusinessException("该账号已被禁用，请联系管理员");
        }

        // 登录成功 —— 失败次数自动清零，避免正常用户被历史失败误伤
        loginAttemptService.clear(username);

        // ④ 签发令牌。用管理端密钥签名，用户端接口验不过
        String token = jwtUtil.createAdminToken(employee.getId(), employee.getUsername(), employee.getName());
        return new AdminLoginVO(token, employee.getId(), employee.getUsername(), employee.getName(), employee.getRole());
    }

    /** 查当前登录人。返回前把密码哈希抹掉，避免跟着响应泄露出去 */
    public Employee getById(Long id) {
        Employee e = employeeMapper.getById(id);
        if (e != null) {
            e.setPassword(null);
        }
        return e;
    }

    /**
     * 按 name / status 查账号列表。
     * 和 getById 一样，返回前必须逐条抹掉密码哈希，否则列表接口会把所有人的密码哈希泄露出去。
     * name 为 null 或空串时由 XML 的 <if> 忽略；status 为 null 时同样忽略。
     */
    public List<Employee> list(String name, Integer status) {
        List<Employee> employees = employeeMapper.list(name, status);
        if (employees != null) {
            for (Employee e : employees) {
                if (e != null) {
                    e.setPassword(null);
                }
            }
        }
        return employees;
    }

    /**
     * 批量停用账号。
     *
     * 两步：
     *   1. 防御性校验 —— 空数组直接拒绝，避免生成 where id in () 这种非法 SQL
     *   2. 一次 update 搞定 —— SQL 用 MyBatis 的 <foreach> 展开成 in (?, ?, ?)，
     *      比在 Java 里循环逐条 update 少很多次数据库往返
     *
     * 返回实际更新的行数，Controller 把它放进 data 里告诉前端停用了几个。
     *
     * 提示（课堂延展）：真实系统里还应排除「当前登录的管理员自己」，
     * 防止管理员把自己停用后没人能再进来 —— 这里作为练习先不做，
     * 实测时也会避开令牌对应的那个账号。
     */
    public int disableBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请选择要停用的账号");
        }
        return employeeMapper.disableBatch(ids);
    }

    /**
     * 新增账号（管理端的「注册」）
     *
     * 三个关键动作：
     *   1. 查重 —— 应用层先挡一次
     *   2. encode —— 明文转哈希，绝不明文入库
     *   3. 兜底 —— 数据库唯一索引 uk_employee_username 挡住并发插入
     */
    public void save(Employee employee) {
        if (!StringUtils.hasText(employee.getUsername())) {
            throw new BusinessException("请输入登录账号");
        }
        if (!StringUtils.hasText(employee.getName())) {
            throw new BusinessException("请输入姓名");
        }
        if (employeeMapper.countByUsername(employee.getUsername().trim(), null) > 0) {
            throw new BusinessException("账号已存在，请更换");
        }

        // 没填密码就用默认密码
        String raw = StringUtils.hasText(employee.getPassword()) ? employee.getPassword() : DEFAULT_PASSWORD;

        employee.setUsername(employee.getUsername().trim());
        // ★ 核心：明文 → BCrypt 哈希。同一个密码每次 encode 结果都不同（因为盐随机）
        employee.setPassword(passwordEncoder.encode(raw));
        employee.setRole(StringUtils.hasText(employee.getRole()) ? employee.getRole() : "EMPLOYEE");
        employee.setStatus(employee.getStatus() == null ? 1 : employee.getStatus());

        employeeMapper.insert(employee);
    }

    /**
     * 修改密码
     *
     * 必须先验原密码，否则令牌被盗后攻击者可以直接改密占号。
     */
    public void changePassword(Long id, PasswordDTO dto) {
        Employee employee = employeeMapper.getById(id);
        if (employee == null) {
            throw new BusinessException("账号不存在");
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), employee.getPassword())) {
            throw new BusinessException("原密码不正确");
        }
        if (dto.getNewPassword().length() < 6) {
            throw new BusinessException("新密码至少 6 位");
        }

        Employee update = new Employee();
        update.setId(id);
        update.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        employeeMapper.update(update);
    }
}
