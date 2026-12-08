package com.ms.learn.workflow;

import io.camunda.client.annotation.Deployment;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 流程中心启动类。
 *
 * <p>本模块是 {@code microservice-learn} 工程中的工作流微服务，定位是"流程中心"：
 * 把 Camunda 8（Zeebe 引擎）的流程定义、流程实例、用户任务、Job Worker 等能力
 * 统一封装成 REST API，供前端 {@code ss-vue} 和其它微服务调用。</p>
 *
 * <p>关键机制说明：</p>
 * <ul>
 *   <li>{@link SpringBootApplication}：开启 Spring Boot 自动装配与组件扫描，
 *       扫描范围为本类所在的 {@code com.ms.learn.workflow} 包及其子包。</li>
 *   <li>{@link Deployment}：Camunda 8 官方 Starter 提供的注解，
 *       应用启动时把 {@code classpath:bpmn/} 下的 BPMN 文件自动部署到 Zeebe 集群。
 *       这样本地起服务后就直接有示例流程可跑，无需手动用 Modeler 部署。
 *       目前部署两条流程：
 *       <ul>
 *         <li>{@code leave-approval.bpmn}：单级请假审批（F-202 示例）；</li>
 *         <li>{@code expense-approval.bpmn}：4 级费用报销审批（F-204）。</li>
 *       </ul>
 *       新增流程时必须把文件加到 {@code resources} 数组中，否则不会自动部署。</li>
 * </ul>
 *
 * <p>注意：{@code @Deployment} 要求被标注的类是 Spring Bean；启动类天然满足该条件。</p>
 */
@SpringBootApplication
@Deployment(resources = {
        "classpath:bpmn/leave-approval.bpmn",
        "classpath:bpmn/expense-approval.bpmn"
})
public class WorkflowCenterApplication {

    /**
     * 应用入口。
     *
     * @param args 命令行参数，可传入 {@code --spring.profiles.active=local} 覆盖默认 profile
     */
    public static void main(String[] args) {
        SpringApplication.run(WorkflowCenterApplication.class, args);
    }
}
