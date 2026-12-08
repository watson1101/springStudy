package com.ms.learn.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ms.learn.common.exception.BizException;
import com.ms.learn.user.dto.OrgNode;
import com.ms.learn.user.dto.OrgRequest;
import com.ms.learn.user.entity.Org;
import com.ms.learn.user.entity.User;
import com.ms.learn.user.mapper.OrgMapper;
import com.ms.learn.user.mapper.UserMapper;
import com.ms.learn.user.mapper.UserOrgMapper;
import com.ms.learn.user.service.OrgService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 组织架构服务实现。
 *
 * <p>核心逻辑：
 * <ol>
 *   <li>创建：校验父组织存在，落库；</li>
 *   <li>树查询：一次性查出所有组织，在内存中按 parentId 组装树（避免 N+1 查询）；</li>
 *   <li>环检测：更新父级时，用递归 CTE 拿到待改组织的子孙集合，若新父级在其中则拒绝；</li>
 *   <li>删除保护：有子组织或成员时拒绝；</li>
 *   <li>成员替换：事务内"先删后插"，保证不产生中间不一致状态。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrgServiceImpl implements OrgService {

    private final OrgMapper orgMapper;
    private final UserOrgMapper userOrgMapper;
    private final UserMapper userMapper;

    @Override
    public Long create(OrgRequest request) {
        Long parentId = request.parentId() == null ? 0L : request.parentId();
        if (parentId != 0L) {
            Org parent = orgMapper.selectById(parentId);
            if (parent == null || !Boolean.TRUE.equals(parent.getEnabled())) {
                throw new BizException(400, "父组织不存在或已停用: " + parentId);
            }
        }

        Org org = new Org();
        org.setName(request.name());
        org.setType(request.type());
        org.setParentId(parentId);
        org.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        org.setEnabled(request.enabled() == null ? Boolean.TRUE : request.enabled());
        orgMapper.insert(org);

        log.info("组织已创建: id={}, name={}, type={}, parentId={}",
                org.getId(), org.getName(), org.getType(), org.getParentId());
        return org.getId();
    }

    @Override
    public List<OrgNode> tree() {
        // 一次性查出全部启用组织，在内存组装树，避免递归查库（N+1 问题）
        List<Org> all = orgMapper.selectList(new LambdaQueryWrapper<Org>()
                .eq(Org::getEnabled, true)
                .orderByAsc(Org::getParentId, Org::getSortOrder, Org::getId));

        // 先给每个组织建立节点对象
        Map<Long, OrgNode> nodeById = new LinkedHashMap<>();
        for (Org org : all) {
            nodeById.put(org.getId(), new OrgNode(org.getId(), org.getName(), org.getType(),
                    org.getParentId(), org.getSortOrder(), new ArrayList<>()));
        }

        // 再按 parentId 挂到父节点上；parentId 不存在（如脏数据）的节点视为根节点
        List<OrgNode> roots = new ArrayList<>();
        for (OrgNode node : nodeById.values()) {
            OrgNode parent = nodeById.get(node.parentId());
            if (parent == null || parent.id().equals(node.id())) {
                roots.add(node);
            } else {
                parent.children().add(node);
            }
        }
        return roots;
    }

    @Override
    public OrgNode getWithChildren(Long id) {
        Org org = orgMapper.selectById(id);
        if (org == null || !Boolean.TRUE.equals(org.getEnabled())) {
            throw new BizException(404, "组织不存在或已停用: " + id);
        }
        List<Org> children = orgMapper.selectByParentId(id);
        List<OrgNode> childNodes = children.stream()
                .map(c -> new OrgNode(c.getId(), c.getName(), c.getType(), c.getParentId(),
                        c.getSortOrder(), Collections.emptyList()))
                .toList();
        return new OrgNode(org.getId(), org.getName(), org.getType(), org.getParentId(),
                org.getSortOrder(), childNodes);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, OrgRequest request) {
        Org org = orgMapper.selectById(id);
        if (org == null) {
            throw new BizException(404, "组织不存在: " + id);
        }

        Long newParentId = request.parentId() == null ? org.getParentId() : request.parentId();
        if (Objects.equals(newParentId, id)) {
            throw new BizException(400, "组织不能将自己的父级设为自身");
        }
        if (newParentId != 0L) {
            Org parent = orgMapper.selectById(newParentId);
            if (parent == null) {
                throw new BizException(400, "父组织不存在: " + newParentId);
            }
            // 环检测：新父级不能是当前组织的子孙
            List<Long> descendants = orgMapper.selectSelfAndDescendantIds(id);
            if (descendants.contains(newParentId)) {
                throw new BizException(400, "不能把组织移动到自己的子级下（会形成环）");
            }
        }

        org.setName(request.name());
        org.setType(request.type());
        org.setParentId(newParentId);
        if (request.sortOrder() != null) {
            org.setSortOrder(request.sortOrder());
        }
        if (request.enabled() != null) {
            org.setEnabled(request.enabled());
        }
        orgMapper.updateById(org);
        log.info("组织已更新: id={}, name={}, parentId={}", id, org.getName(), newParentId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Org org = orgMapper.selectById(id);
        if (org == null) {
            throw new BizException(404, "组织不存在: " + id);
        }
        // 删除保护：有子组织或成员时拒绝，避免误删导致数据孤儿
        long children = orgMapper.countChildren(id);
        if (children > 0) {
            throw new BizException(400, "该组织下还有 " + children + " 个子组织，请先删除子组织");
        }
        long members = userOrgMapper.countMembers(id);
        if (members > 0) {
            throw new BizException(400, "该组织下还有 " + members + " 名成员，请先移出成员");
        }
        orgMapper.deleteById(id);
        log.info("组织已删除: id={}, name={}", id, org.getName());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceUserOrgs(Long userId, List<Long> orgIds) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(404, "用户不存在: " + userId);
        }
        List<Long> target = orgIds == null ? Collections.emptyList() : orgIds.stream().distinct().toList();

        // 校验所有目标组织存在且启用
        if (!target.isEmpty()) {
            List<Org> orgs = orgMapper.selectBatchIds(target);
            Set<Long> found = orgs.stream()
                    .filter(o -> Boolean.TRUE.equals(o.getEnabled()))
                    .map(Org::getId)
                    .collect(Collectors.toSet());
            List<Long> invalid = target.stream().filter(id -> !found.contains(id)).toList();
            if (!invalid.isEmpty()) {
                throw new BizException(400, "组织不存在或已停用: " + invalid);
            }
        }

        // 全量替换：先清空旧关联，再插入新关联（事务保证原子性）
        userOrgMapper.deleteAllByUserId(userId);
        for (Long orgId : target) {
            userOrgMapper.insertUserOrg(userId, orgId);
        }
        log.info("用户组织已替换: userId={}, orgIds={}", userId, target);
    }
}
