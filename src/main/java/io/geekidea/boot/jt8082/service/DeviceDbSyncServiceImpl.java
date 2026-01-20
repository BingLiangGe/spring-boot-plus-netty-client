package io.geekidea.boot.jt8082.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.domain.BindCodeLogsDO;
import io.geekidea.boot.jt8082.domain.ContainerDO;
import io.geekidea.boot.jt8082.mapper.BindCodeLogsMapper;
import io.geekidea.boot.jt8082.mapper.ContainerMapper;
import io.netty.channel.Channel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * DB 同步实现（MyBatis-Plus）
 *
 * 核心目标：
 * 1) 启动时批量生成设备 -> 确保写入 t_container（字段补全）
 * 2) 连接建立/断开时，更新 online_status/online_time/offline_time
 */
@Service
@RequiredArgsConstructor
public class DeviceDbSyncServiceImpl implements DeviceDbSyncService {

    private static final Logger log = LoggerFactory.getLogger(DeviceDbSyncServiceImpl.class);

    private final SimulatorProperties props;
    private final ContainerMapper containerMapper;
    private final BindCodeLogsMapper bindCodeLogsMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void prepareBeforeConnect(List<DeviceSession> sessions) {
        if (sessions == null || sessions.isEmpty()) return;

        if (props.isEnsureContainerBeforeConnect()) {
            ensureContainersExist(sessions);
        }

        if (props.isWriteBindLog()) {
            insertBindLogs(sessions);
        }
    }

    /**
     * 确保 t_container 里存在这些设备（不存在则插入）
     * - 按 chip_imei 去重判断
     * - 插入时把字段补全（尽量不依赖 MySQL 默认值）
     */
    private void ensureContainersExist(List<DeviceSession> sessions) {
        List<String> imeis = sessions.stream()
                .map(DeviceSession::getImei)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        if (imeis.isEmpty()) return;

        // 1) 查库已存在的 chip_imei
        List<ContainerDO> existList = containerMapper.selectList(
                new LambdaQueryWrapper<ContainerDO>()
                        .select(ContainerDO::getChipImei)
                        .in(ContainerDO::getChipImei, imeis)
        );

        Set<String> existImeis = existList.stream()
                .map(ContainerDO::getChipImei)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        // 2) 组装待插入数据
        Date now = new Date();

        List<ContainerDO> toInsert = new ArrayList<>(sessions.size());
        for (DeviceSession s : sessions) {
            if (s == null || s.getImei() == null) continue;
            if (existImeis.contains(s.getImei())) continue;

            ContainerDO c = new ContainerDO();

            // ====== 主标识/关联字段 ======
            c.setBelongId(props.getBelongId());
            c.setContainerName(buildContainerName(s.getImei()));
            c.setChipSn(s.getSn());
            c.setChipImei(s.getImei());
            c.setQrcode(s.getQrCode());

            // ====== 版本/点位/模板/代理/网点/员工（可选）======
            c.setVersion(null);
            c.setPrevVersion(null);
            c.setLocationId(props.getLocationId());
            c.setTemplateId(props.getTemplateId());
            c.setAgentId(props.getAgentId());
            c.setSiteId(props.getSiteId());
            c.setStaffId(props.getStaffId());

            // ====== 业务状态字段（尽量显式写入）======
            c.setRepairStatus(nvl(props.getRepairStatus(), 0));

            c.setCellStatus(nvl(props.getCellStatus(), 0));
            c.setCellStatusTime(now);

            c.setOnlineStatus(nvl(props.getOnlineStatus(), 0)); // 初始离线
            c.setOnlineTime(now);                               // 你表里 NOT NULL，写上更稳
            c.setOfflineTime(null);

            c.setUseStatus(nvl(props.getUseStatus(), 0));
            c.setUseTime(null);

            // ====== NOT NULL 字段：type_code / nums ======
            c.setTypeCode(props.getContainerTypeCode());
            c.setNums(props.getContainerNums() == null ? 1 : props.getContainerNums());

            // ====== 电量/休眠/信号/删除 ======
            c.setBattleLevel(nvl(props.getBattleLevel(), 0));
            c.setBattleStatus(nvl(props.getBattleStatus(), 0));
            c.setUpdateBattleTime(null);

            c.setSleepStatus(nvl(props.getSleepStatus(), 0));
            c.setRssi(nvl(props.getRssi(), 99));

            c.setDelFlag(nvl(props.getDelFlag(), 0));

            // ====== 审计字段 ======
            c.setCreator(props.getCreator());
            c.setCreateName(props.getCreateName());
            c.setCreateTime(now);

            c.setUpdater(props.getUpdater());
            c.setUpdateName(props.getUpdateName());
            c.setUpdateTime(now);

            // ====== 机械/运行状态 ======
            c.setInLimitStatus(nvl(props.getInLimitStatus(), 1));
            c.setOutLimitStatus(nvl(props.getOutLimitStatus(), 1));
            c.setLockStatus(nvl(props.getLockStatus(), 0));

            c.setRuntimeStatus(nvl(props.getRuntimeStatus(), 1));
            c.setRuntimeError(null);
            c.setOnlineTime(new Date());
            c.setVersion("LC-SZJ-01-030-V25090518");
            c.setBindTime(new Date());
            toInsert.add(c);
        }

        // 3) 插入
        if (!toInsert.isEmpty()) {
            for (ContainerDO c : toInsert) {
                containerMapper.insert(c);
            }
            log.info("[DB_PREPARE] ensured t_container inserted={}", toInsert.size());
        } else {
            log.info("[DB_PREPARE] all devices already exist in t_container, total={}", sessions.size());
        }
    }

    private String buildContainerName(String imei) {
        // 示例：测试柜-824529（取后 6 位）
        String prefix = props.getContainerNamePrefix() == null ? "测试柜-" : props.getContainerNamePrefix();
        if (imei == null) return prefix + "unknown";
        String tail = imei.length() <= 6 ? imei : imei.substring(imei.length() - 6);
        return prefix + tail;
    }

    private Integer nvl(Integer v, Integer def) {
        return v == null ? def : v;
    }

    /**
     * 插入绑定日志 tl_device_bind_record（operate_type=1 绑定）
     */
    private void insertBindLogs(List<DeviceSession> sessions) {
        int inserted = 0;
        Date now = new Date();

        for (DeviceSession s : sessions) {
            if (s == null) continue;

            BindCodeLogsDO logRow = new BindCodeLogsDO();
            logRow.setQrCode(s.getQrCode());
            logRow.setImei(s.getImei());
            logRow.setSn(s.getSn());
            logRow.setOperateType(1);
            logRow.setRemark(null);

            logRow.setCreator(props.getCreator());
            logRow.setCreateName(props.getCreateName());
            logRow.setCreateTime(now);

            logRow.setUpdater(props.getUpdater());
            logRow.setUpdateName(props.getUpdateName());
            logRow.setUpdateTime(now);

            bindCodeLogsMapper.insert(logRow);
            inserted++;
        }
        log.info("[DB_PREPARE] inserted bind logs tl_device_bind_record={}", inserted);
    }

    @Override
    public void markOnline(DeviceSession session, Channel ch) {
        if (session == null) return;

        Date now = new Date();
        int rows = containerMapper.update(
                null,
                new LambdaUpdateWrapper<ContainerDO>()
                        .eq(ContainerDO::getChipImei, session.getImei())
                        .set(ContainerDO::getOnlineStatus, 1)
                        .set(ContainerDO::getOnlineTime, now)
                        .set(ContainerDO::getOfflineTime, null)
        );

        if (rows > 0) {
            log.info("[DB_ONLINE] imei={} ch={} local={} remote={}",
                    session.getImei(),
                    ch == null ? "null" : ch.id().asShortText(),
                    ch == null ? "null" : ch.localAddress(),
                    ch == null ? "null" : ch.remoteAddress());
        } else {
            log.warn("[DB_ONLINE_WARN] imei={} not found in t_container (no rows updated)", session.getImei());
        }
    }

    @Override
    public void markOffline(DeviceSession session, Channel ch, String reason) {
        if (session == null) return;

        Date now = new Date();
        int rows = containerMapper.update(
                null,
                new LambdaUpdateWrapper<ContainerDO>()
                        .eq(ContainerDO::getChipImei, session.getImei())
                        .set(ContainerDO::getOnlineStatus, 0)
                        .set(ContainerDO::getOfflineTime, now)
        );

        if (rows > 0) {
            log.warn("[DB_OFFLINE] imei={} ch={} reason={} local={} remote={}",
                    session.getImei(),
                    ch == null ? "null" : ch.id().asShortText(),
                    reason,
                    ch == null ? "null" : ch.localAddress(),
                    ch == null ? "null" : ch.remoteAddress());
        } else {
            log.warn("[DB_OFFLINE_WARN] imei={} not found in t_container (no rows updated), reason={}",
                    session.getImei(), reason);
        }
    }

    @Override
    public void markConnectFail(DeviceSession session, String host, int port, Throwable cause) {
        log.error("[CONNECT_FAIL] imei={} remote={}:{} err={}",
                session == null ? "null" : session.getImei(),
                host, port,
                cause == null ? "null" : (cause.getClass().getName() + ": " + cause.getMessage()),
                cause);
    }
}
