package io.geekidea.boot.jt8082.service;

import io.geekidea.boot.jt8082.DeviceSession;
import io.netty.channel.Channel;

import java.util.List;

/**
 * 模拟器 DB 同步服务：
 * - 连接前：确保 t_container 存在（必要字段）
 * - 连接成功：标记在线
 * - 断开/异常：标记离线
 * - 可选：写 tl_device_bind_record 绑定日志
 */
public interface DeviceDbSyncService {

    /**
     * 启动前批量准备（写入 t_container，必要时写绑定日志表）
     */
    void prepareBeforeConnect(List<DeviceSession> sessions);

    /**
     * 连接成功后标记在线
     */
    void markOnline(DeviceSession session, Channel ch);

    /**
     * 断开/异常后标记离线
     */
    void markOffline(DeviceSession session, Channel ch, String reason);

    /**
     * connect 失败记录（可选，只打日志/扩展字段）
     */
    void markConnectFail(DeviceSession session, String host, int port, Throwable cause);



}
