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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * 设备数据库同步服务实现类（MyBatis-Plus 批量版 + 在线/离线异步版）
 *
 * 核心改造点：
 * ✅ markOnline / markOffline 变为异步提交到 simDbExecutor
 * ✅ 绝不在 Netty EventLoop 线程里做 JDBC
 */
@Service
@RequiredArgsConstructor
public class DeviceDbSyncServiceImpl implements DeviceDbSyncService {

    private static final Logger log = LoggerFactory.getLogger(DeviceDbSyncServiceImpl.class);

    private final SimulatorProperties props;

    private final ContainerService containerService;
    private final BindCodeLogsService bindCodeLogsService;

    @Qualifier("simDbExecutor")
    private final ThreadPoolTaskExecutor simDbExecutor;

    // 统计：便于你压测时观察是否“事件堆积”
    private final AtomicLong onlineQueued = new AtomicLong();
    private final AtomicLong offlineQueued = new AtomicLong();
    private final AtomicLong dbRejected = new AtomicLong();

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

    // ===========================
    // ✅ 连接前：确保 t_container 存在
    // ===========================
    private void ensureContainersExist(List<DeviceSession> sessions) {
        List<String> imeis = sessions.stream()
                .filter(Objects::nonNull)
                .map(DeviceSession::getImei)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        if (imeis.isEmpty()) return;

        Set<String> existImeis = queryExistingImeisByChunks(imeis);

        Date now = new Date();
        List<ContainerDO> toInsert = new ArrayList<>();
        Set<String> willInsertImeis = new HashSet<>();

        for (DeviceSession s : sessions) {
            if (s == null || s.getImei() == null) continue;

            String imei = s.getImei();
            if (existImeis.contains(imei)) continue;
            if (!willInsertImeis.add(imei)) continue;

            ContainerDO c = new ContainerDO();
            c.setBelongId(props.getBelongId());
            c.setContainerName(buildContainerName(imei));
            c.setChipSn(s.getSn());
            c.setChipImei(imei);
            c.setQrcode(s.getQrCode());

            c.setVersion("LC-SZJ-01-030-V25090518");

            c.setLocationId(props.getLocationId());
            c.setTemplateId(props.getTemplateId());
            c.setAgentId(props.getAgentId());
            c.setSiteId(props.getSiteId());
            c.setStaffId(props.getStaffId());

            c.setRepairStatus(nvl(props.getRepairStatus(), 0));

            c.setCellStatus(nvl(props.getCellStatus(), 0));
            c.setCellStatusTime(now);

            c.setOnlineStatus(nvl(props.getOnlineStatus(), 0));
            c.setOnlineTime(now);
            c.setOfflineTime(null);

            c.setUseStatus(nvl(props.getUseStatus(), 0));
            c.setUseTime(null);

            c.setTypeCode(props.getContainerTypeCode());
            c.setNums(props.getContainerNums() == null ? 1 : props.getContainerNums());

            c.setBattleLevel(nvl(props.getBattleLevel(), 0));
            c.setBattleStatus(nvl(props.getBattleStatus(), 0));
            c.setUpdateBattleTime(null);

            c.setSleepStatus(nvl(props.getSleepStatus(), 0));
            c.setRssi(nvl(props.getRssi(), 99));

            c.setDelFlag(nvl(props.getDelFlag(), 0));

            c.setCreator(props.getCreator());
            c.setCreateName(props.getCreateName());
            c.setCreateTime(now);

            c.setUpdater(props.getUpdater());
            c.setUpdateName(props.getUpdateName());
            c.setUpdateTime(now);

            c.setInLimitStatus(nvl(props.getInLimitStatus(), 1));
            c.setOutLimitStatus(nvl(props.getOutLimitStatus(), 1));
            c.setLockStatus(nvl(props.getLockStatus(), 0));

            c.setRuntimeStatus(nvl(props.getRuntimeStatus(), 1));
            c.setRuntimeError(null);

            c.setBindTime(now);

            toInsert.add(c);
        }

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

    private void insertBindLogs(List<DeviceSession> sessions) {
        Date now = new Date();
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

        if (!logs.isEmpty()) {
            int batchSize = props.getDbBatchSize() == null ? 1000 : props.getDbBatchSize();
            boolean ok = bindCodeLogsService.saveBatch(logs, batchSize);
            log.info("[DB_PREPARE] insert bind logs done, size={}, batchSize={}, ok={}", logs.size(), batchSize, ok);
        }
    }

    // ===========================
    // ✅ 在线/离线：异步写库（关键）
    // ===========================
    @Override
    public void markOnline(DeviceSession session, Channel ch) {
        if (session == null || session.getImei() == null) return;

        final String imei = session.getImei();
        final String chId = ch == null ? "null" : ch.id().asShortText();
        final String local = ch == null ? "null" : String.valueOf(ch.localAddress());
        final String remote = ch == null ? "null" : String.valueOf(ch.remoteAddress());

        try {
            onlineQueued.incrementAndGet();
            simDbExecutor.execute(() -> doMarkOnline(imei, chId, local, remote));
        } catch (RejectedExecutionException ex) {
            long r = dbRejected.incrementAndGet();
            log.error("[DB_REJECT] markOnline rejected, imei={}, rejectedCount={}", imei, r);
        }
    }

    private void doMarkOnline(String imei, String chId, String local, String remote) {
        try {
            Date now = new Date();
            boolean ok = containerService.update(
                    new LambdaUpdateWrapper<ContainerDO>()
                            .eq(ContainerDO::getChipImei, imei)
                            .set(ContainerDO::getOnlineStatus, 1)
                            .set(ContainerDO::getOnlineTime, now)
                            .set(ContainerDO::getOfflineTime, null)
            );

            if (ok) {
                log.debug("[DB_ONLINE] imei={} ch={} local={} remote={}", imei, chId, local, remote);
            } else {
                log.warn("[DB_ONLINE_WARN] not found in t_container imei={}", imei);
            }
        } catch (Exception e) {
            log.error("[DB_ONLINE_ERR] imei={} err={}", imei, e.getMessage(), e);
        }
    }

    @Override
    public void markOffline(DeviceSession session, Channel ch, String reason) {
        if (session == null || session.getImei() == null) return;

        final String imei = session.getImei();
        final String chId = ch == null ? "null" : ch.id().asShortText();
        final String local = ch == null ? "null" : String.valueOf(ch.localAddress());
        final String remote = ch == null ? "null" : String.valueOf(ch.remoteAddress());
        final String rs = reason == null ? "unknown" : reason;

        try {
            offlineQueued.incrementAndGet();
            simDbExecutor.execute(() -> doMarkOffline(imei, chId, local, remote, rs));
        } catch (RejectedExecutionException ex) {
            long r = dbRejected.incrementAndGet();
            log.error("[DB_REJECT] markOffline rejected, imei={}, rejectedCount={}", imei, r);
        }
    }

    private void doMarkOffline(String imei, String chId, String local, String remote, String reason) {
        try {
            Date now = new Date();
            boolean ok = containerService.update(
                    new LambdaUpdateWrapper<ContainerDO>()
                            .eq(ContainerDO::getChipImei, imei)
                            .set(ContainerDO::getOnlineStatus, 0)
                            .set(ContainerDO::getOfflineTime, now)
            );

            if (ok) {
                log.debug("[DB_OFFLINE] imei={} ch={} reason={} local={} remote={}",
                        imei, chId, reason, local, remote);
            } else {
                log.warn("[DB_OFFLINE_WARN] not found in t_container imei={}, reason={}", imei, reason);
            }
        } catch (Exception e) {
            log.error("[DB_OFFLINE_ERR] imei={} reason={} err={}", imei, reason, e.getMessage(), e);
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
