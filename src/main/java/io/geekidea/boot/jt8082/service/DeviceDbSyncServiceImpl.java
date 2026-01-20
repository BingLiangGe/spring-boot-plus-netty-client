package io.geekidea.boot.jt8082.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.domain.BindCodeLogsDO;
import io.geekidea.boot.jt8082.domain.ContainerDO;
import io.netty.channel.Channel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 设备数据库同步服务实现类（MyBatis-Plus 真批量版）
 *
 * 核心功能：
 * 1) 连接前：确保 t_container 存在设备（按 chip_imei 去重，saveBatch 批量插入）
 * 2) 连接前：写入绑定日志（saveBatch 批量插入）
 * 3) 上线/离线：更新 online_status/online_time/offline_time
 */
@Service
@RequiredArgsConstructor
public class DeviceDbSyncServiceImpl implements DeviceDbSyncService {

    private static final Logger log = LoggerFactory.getLogger(DeviceDbSyncServiceImpl.class);

    /** 模拟器配置属性 */
    private final SimulatorProperties props;

    /** MP Service：t_container（用于 saveBatch / update / list） */
    private final ContainerService containerService;

    /** MP Service：tl_device_bind_record（用于 saveBatch） */
    private final BindCodeLogsService bindCodeLogsService;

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
     * 确保 t_container 中存在这些设备（不存在则批量插入）
     * - 按 chip_imei 去重
     * - 查询已存在 imei：分片 IN 查询（避免一次 IN 太长）
     * - 插入：saveBatch 真正批处理
     */
    private void ensureContainersExist(List<DeviceSession> sessions) {
        // 1) 提取 imei（去 null + 去重）
        List<String> imeis = sessions.stream()
                .filter(Objects::nonNull)
                .map(DeviceSession::getImei)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        if (imeis.isEmpty()) return;

        // 2) 查库：已存在的 imei（分片查询，避免 IN 过长）
        Set<String> existImeis = queryExistingImeisByChunks(imeis);

        // 3) 组装待插入数据（也要避免 sessions 内部重复 imei 造成重复 insert）
        Date now = new Date();
        List<ContainerDO> toInsert = new ArrayList<>();
        Set<String> willInsertImeis = new HashSet<>(); // 本批次内去重

        for (DeviceSession s : sessions) {
            if (s == null || s.getImei() == null) continue;

            String imei = s.getImei();
            if (existImeis.contains(imei)) continue;         // 已存在跳过
            if (!willInsertImeis.add(imei)) continue;        // 本批次重复跳过

            ContainerDO c = new ContainerDO();

            // ====== 主标识/关联字段 ======
            c.setBelongId(props.getBelongId());
            c.setContainerName(buildContainerName(imei));
            c.setChipSn(s.getSn());
            c.setChipImei(imei);
            c.setQrcode(s.getQrCode());

            // ====== 版本/点位/模板/代理/网点/员工 ======
            // 你原代码先 set null 再 set 常量，会造成“写法不干净”，这里统一按 props 来
            c.setVersion("LC-SZJ-01-030-V25090518"); // 建议 properties 里配置
            //c.setPrevVersion(props.getPrevVersion());

            c.setLocationId(props.getLocationId());
            c.setTemplateId(props.getTemplateId());
            c.setAgentId(props.getAgentId());
            c.setSiteId(props.getSiteId());
            c.setStaffId(props.getStaffId());

            // ====== 业务状态字段 ======
            c.setRepairStatus(nvl(props.getRepairStatus(), 0));

            c.setCellStatus(nvl(props.getCellStatus(), 0));
            c.setCellStatusTime(now);

            c.setOnlineStatus(nvl(props.getOnlineStatus(), 0));
            c.setOnlineTime(now);
            c.setOfflineTime(null);

            c.setUseStatus(nvl(props.getUseStatus(), 0));
            c.setUseTime(null);

            // ====== NOT NULL 字段 ======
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

            // ====== 绑定时间 ======
            c.setBindTime(now);

            toInsert.add(c);
        }

        // 4) 真批量插入：saveBatch（会按 batchSize 分批 flush，减少 SQL 往返）
        if (!toInsert.isEmpty()) {
            int batchSize = props.getDbBatchSize() == null ? 1000 : props.getDbBatchSize();
            boolean ok = containerService.saveBatch(toInsert, batchSize);

            log.info("[DB_PREPARE] ensure t_container done, sessions={}, exist={}, toInsert={}, batchSize={}, ok={}",
                    sessions.size(), existImeis.size(), toInsert.size(), batchSize, ok);
        } else {
            log.info("[DB_PREPARE] all containers already exist, sessions={}, exist={}",
                    sessions.size(), existImeis.size());
        }
    }

    /**
     * 分片查询已存在 IMEI（避免 in(...) 一次传太多导致 SQL 过长/参数过多）
     */
    private Set<String> queryExistingImeisByChunks(List<String> imeis) {
        int chunkSize = props.getInQueryBatchSize() == null ? 1000 : props.getInQueryBatchSize();
        Set<String> existImeis = new HashSet<>();

        for (int i = 0; i < imeis.size(); i += chunkSize) {
            int end = Math.min(i + chunkSize, imeis.size());
            List<String> part = imeis.subList(i, end);

            List<ContainerDO> existList = containerService.list(
                    new LambdaQueryWrapper<ContainerDO>()
                            .select(ContainerDO::getChipImei)
                            .in(ContainerDO::getChipImei, part)
            );

            if (existList != null && !existList.isEmpty()) {
                for (ContainerDO d : existList) {
                    if (d != null && d.getChipImei() != null) {
                        existImeis.add(d.getChipImei());
                    }
                }
            }
        }
        return existImeis;
    }

    private String buildContainerName(String imei) {
        String prefix = props.getContainerNamePrefix() == null ? "测试柜-" : props.getContainerNamePrefix();
        if (imei == null) return prefix + "unknown";
        String tail = imei.length() <= 6 ? imei : imei.substring(imei.length() - 6);
        return prefix + tail;
    }

    private Integer nvl(Integer v, Integer def) {
        return v == null ? def : v;
    }

    /**
     * 批量插入绑定日志（saveBatch）
     */
    private void insertBindLogs(List<DeviceSession> sessions) {
        Date now = new Date();

        // 1) 组装日志列表（可顺手去重：按 imei/qrCode/sn）
        List<BindCodeLogsDO> logs = new ArrayList<>(sessions.size());
        for (DeviceSession s : sessions) {
            if (s == null) continue;

            BindCodeLogsDO row = new BindCodeLogsDO();
            row.setQrCode(s.getQrCode());
            row.setImei(s.getImei());
            row.setSn(s.getSn());
            row.setOperateType(1);
            row.setRemark(null);

            row.setCreator(props.getCreator());
            row.setCreateName(props.getCreateName());
            row.setCreateTime(now);

            row.setUpdater(props.getUpdater());
            row.setUpdateName(props.getUpdateName());
            row.setUpdateTime(now);

            logs.add(row);
        }

        // 2) 真批量写库
        if (!logs.isEmpty()) {
            int batchSize = props.getDbBatchSize() == null ? 1000 : props.getDbBatchSize();
            boolean ok = bindCodeLogsService.saveBatch(logs, batchSize);
            log.info("[DB_PREPARE] insert bind logs done, size={}, batchSize={}, ok={}", logs.size(), batchSize, ok);
        } else {
            log.info("[DB_PREPARE] insert bind logs skipped, logs empty");
        }
    }

    @Override
    public void markOnline(DeviceSession session, Channel ch) {
        if (session == null || session.getImei() == null) return;

        Date now = new Date();
        boolean ok = containerService.update(
                new LambdaUpdateWrapper<ContainerDO>()
                        .eq(ContainerDO::getChipImei, session.getImei())
                        .set(ContainerDO::getOnlineStatus, 1)
                        .set(ContainerDO::getOnlineTime, now)
                        .set(ContainerDO::getOfflineTime, null)
        );

        if (ok) {
            log.info("[DB_ONLINE] imei={} ch={} local={} remote={}",
                    session.getImei(),
                    ch == null ? "null" : ch.id().asShortText(),
                    ch == null ? "null" : ch.localAddress(),
                    ch == null ? "null" : ch.remoteAddress());
        } else {
            log.warn("[DB_ONLINE_WARN] not found in t_container imei={}", session.getImei());
        }
    }

    @Override
    public void markOffline(DeviceSession session, Channel ch, String reason) {
        if (session == null || session.getImei() == null) return;

        Date now = new Date();
        boolean ok = containerService.update(
                new LambdaUpdateWrapper<ContainerDO>()
                        .eq(ContainerDO::getChipImei, session.getImei())
                        .set(ContainerDO::getOnlineStatus, 0)
                        .set(ContainerDO::getOfflineTime, now)
        );

        if (ok) {
            log.warn("[DB_OFFLINE] imei={} ch={} reason={} local={} remote={}",
                    session.getImei(),
                    ch == null ? "null" : ch.id().asShortText(),
                    reason,
                    ch == null ? "null" : ch.localAddress(),
                    ch == null ? "null" : ch.remoteAddress());
        } else {
            log.warn("[DB_OFFLINE_WARN] not found in t_container imei={}, reason={}", session.getImei(), reason);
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
