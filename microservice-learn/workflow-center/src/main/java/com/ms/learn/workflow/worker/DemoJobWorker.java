package com.ms.learn.workflow.worker;

import io.camunda.client.annotation.JobWorker;
import io.camunda.client.annotation.Variable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Job Worker 示例：演示 Camunda 8 的"自动任务处理器"机制。
 *
 * <p>工作原理：</p>
 * <ol>
 *   <li>BPMN 里的 Service Task 通过 {@code zeebe:taskDefinition type="archiveLeaveRequest"}
 *       声明一个 Job 类型；</li>
 *   <li>流程执行到该节点时，引擎生成 Job 并等待；</li>
 *   <li>本类的 {@code @JobWorker} 方法向引擎轮询该类型的 Job，拿到后执行业务逻辑；</li>
 *   <li>方法正常返回时，Starter 自动完成 Job（autoComplete 默认 true），流程继续往后走。</li>
 * </ol>
 *
 * <p>与 Flowable 7 的对比（帮助理解技术差异）：</p>
 * <p>Flowable 里 Service Task 通常是进程内直接调用 JavaDelegate；
 * Camunda 8 把引擎和业务逻辑彻底解耦，Worker 是独立进程通过网络领取任务，
 * 因此天然支持跨语言（Java/Node/Python）和独立扩缩容。</p>
 */
@Slf4j
@Component
public class DemoJobWorker {

    /**
     * 归档请假申请。
     *
     * <p>{@code @Variable} 用于声明要获取的流程变量：</p>
     * <ul>
     *   <li>{@code applicant}：申请人，由启动流程时传入；</li>
     *   <li>{@code days}：请假天数；这里显式写 name="days"，
     *       也可依赖编译参数 {@code -parameters} 自动按方法参数名映射。</li>
     * </ul>
     *
     * <p>注意：Job 类型默认取自方法名，这里显式写 type 是为了让代码与 BPMN 的
     * {@code zeebe:taskDefinition type} 一一对应，避免改方法名导致流程卡住。</p>
     *
     * @param applicant 流程变量：申请人
     * @param days      流程变量：请假天数
     */
    @JobWorker(type = "archiveLeaveRequest")
    public void archiveLeaveRequest(@Variable String applicant,
                                    @Variable(name = "days") Integer days) {
        // 真实项目中这里会写数据库归档表 / 调用归档服务；
        // 学习项目只打日志，便于在控制台观察 Worker 确实被触发了。
        log.info("[归档Job] 申请人={}, 天数={}, 处理时间={}", applicant, days, java.time.LocalDateTime.now());
    }
}
