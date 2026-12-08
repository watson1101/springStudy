package com.ms.learn.user;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 组织架构与人员查询集成测试（对应需求 F-110 / F-111）。
 *
 * <p>测试方式：H2 内存库 + MockMvc，不依赖外部中间件。
 * 使用 {@code X-Internal-Call} 请求头模拟内部服务调用，绕过登录但验证功能逻辑；
 * 单独测试未携带该请求头时返回 401（鉴权生效）。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrganizationIntegrationTest {

    private static final String INTERNAL_HEADER = "X-Internal-Call";
    private static final String INTERNAL_TOKEN = "dev-internal-call-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        // 每个用例前清空组织关联与组织，保证测试隔离
        jdbcTemplate.execute("DELETE FROM t_user_org");
        jdbcTemplate.execute("DELETE FROM t_org");
    }

    // ------------------------------------------------------------------
    // F-110 组织架构
    // ------------------------------------------------------------------

    @Test
    void createNestedOrganizationsAndBuildTree() throws Exception {
        // 创建根节点（parentId=0）
        Long companyId = createOrg("总部", "公司", 0L);
        // 在总部下创建分公司，再在分公司下创建部门
        Long branchId = createOrg("技术分公司", "分公司", companyId);
        Long deptId = createOrg("研发部", "部门", branchId);

        // 查询整棵树，验证任意层级嵌套
        MvcResult result = mockMvc.perform(get("/api/user/org/tree")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        String json = result.getResponse().getContentAsString();

        assertThat((Object) JsonPath.read(json, "$.data.length()")).isEqualTo(1);
        assertThat((Object) JsonPath.read(json, "$.data[0].name")).isEqualTo("总部");
        assertThat((Object) JsonPath.read(json, "$.data[0].children[0].name")).isEqualTo("技术分公司");
        assertThat((Object) JsonPath.read(json, "$.data[0].children[0].children[0].name")).isEqualTo("研发部");
        assertThat((Object) JsonPath.read(json, "$.data[0].children[0].children[0].type")).isEqualTo("部门");
    }

    @Test
    void rejectCycleWhenMovingOrgUnderItsDescendant() throws Exception {
        Long root = createOrg("总部", "公司", 0L);
        Long child = createOrg("分公司", "分公司", root);

        // 尝试把 root 移动到自己的子级 child 下 → 应拒绝（环检测）
        mockMvc.perform(put("/api/user/org/" + root)
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orgJson("总部", "公司", child)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("环")));
    }

    @Test
    void rejectDeletingOrgWithChildren() throws Exception {
        Long root = createOrg("总部", "公司", 0L);
        createOrg("分公司", "分公司", root);

        // 有子组织时删除应被拒绝（删除保护）
        mockMvc.perform(delete("/api/user/org/" + root)
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("子组织")));
    }

    // ------------------------------------------------------------------
    // F-111 人员查询
    // ------------------------------------------------------------------

    @Test
    void searchUsersByMultipleConditions() throws Exception {
        // 直接插入测试数据（绕过注册接口以便设置员工号/电话/地址）
        jdbcTemplate.update("""
                INSERT INTO t_user (username, password_hash, nickname, email, employee_no, phone, address)
                VALUES ('zhangsan', '$2a$10$fake', '张三', 'zs@test.com', 'E001', '13800138000', '上海市浦东新区')
                """);
        jdbcTemplate.update("""
                INSERT INTO t_user (username, password_hash, nickname, email, employee_no, phone, address)
                VALUES ('lisi', '$2a$10$fake', '李四', 'ls@test.com', 'E002', '13900139000', '北京市海淀区')
                """);

        // 按员工号精确查
        mockMvc.perform(get("/api/user/search")
                        .param("employeeNo", "E001")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].nickname").value("张三"))
                .andExpect(jsonPath("$.data[0].employeeNo").value("E001"));

        // 按姓名模糊查（昵称或登录名）
        mockMvc.perform(get("/api/user/search")
                        .param("name", "张")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].username").value("zhangsan"));

        // 按地址模糊查
        mockMvc.perform(get("/api/user/search")
                        .param("address", "浦东")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].employeeNo").value("E001"));

        // 组合查询（员工号 + 电话）
        mockMvc.perform(get("/api/user/search")
                        .param("employeeNo", "E001")
                        .param("phone", "138")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void searchOrgMembersDirectAndWithChildren() throws Exception {
        // 组织树：总部 → 分公司 → 研发部
        Long root = createOrg("总部", "公司", 0L);
        Long branch = createOrg("分公司", "分公司", root);
        Long dept = createOrg("研发部", "部门", branch);

        // 三个用户：分别在总部、分公司、研发部
        Long u1 = insertUser("u1", "总部员工");
        Long u2 = insertUser("u2", "分公司员工");
        Long u3 = insertUser("u3", "研发部员工");
        jdbcTemplate.update("INSERT INTO t_user_org (user_id, org_id) VALUES (?, ?)", u1, root);
        jdbcTemplate.update("INSERT INTO t_user_org (user_id, org_id) VALUES (?, ?)", u2, branch);
        jdbcTemplate.update("INSERT INTO t_user_org (user_id, org_id) VALUES (?, ?)", u3, dept);

        // 同一员工同时属于多个组织（F-111-03）
        jdbcTemplate.update("INSERT INTO t_user_org (user_id, org_id) VALUES (?, ?)", u1, dept);

        // 仅直属成员：总部 → 1 人
        mockMvc.perform(get("/api/user/search/by-org/" + root)
                        .param("includeChildren", "false")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].username").value("u1"));

        // 含子级成员：总部 → u1 + u2 + u3（u1 虽在总部和研发部，但 DISTINCT 去重只返回一次）
        mockMvc.perform(get("/api/user/search/by-org/" + root)
                        .param("includeChildren", "true")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        // 未携带内部标识头、未登录 → 401（鉴权生效）
        mockMvc.perform(get("/api/user/org/tree"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/user/search"))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------
    // 测试辅助方法
    // ------------------------------------------------------------------

    /** 通过接口创建组织，返回新组织 ID */
    private Long createOrg(String name, String type, Long parentId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/user/org")
                        .header(INTERNAL_HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orgJson(name, type, parentId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.data.id");
        return ((Number) id).longValue();
    }

    private String orgJson(String name, String type, Long parentId) {
        return """
                {
                  "name": "%s",
                  "type": "%s",
                  "parentId": %d,
                  "sortOrder": 0,
                  "enabled": true
                }
                """.formatted(name, type, parentId);
    }

    /** 直接插入用户，返回自增 ID */
    private Long insertUser(String username, String nickname) {
        jdbcTemplate.update("""
                INSERT INTO t_user (username, password_hash, nickname, email)
                VALUES (?, '$2a$10$fake', ?, ?)
                """, username, nickname, username + "@test.com");
        return jdbcTemplate.queryForObject("SELECT id FROM t_user WHERE username = ?", Long.class, username);
    }
}
