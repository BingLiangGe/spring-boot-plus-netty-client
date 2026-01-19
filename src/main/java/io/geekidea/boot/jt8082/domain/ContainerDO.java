package io.geekidea.boot.jt8082.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 货柜表 DO：t_container
 *
 * 说明：
 * 1) 字段命名遵循 MyBatis-Plus 默认规则：下划线 -> 驼峰（chip_imei -> chipImei）
 * 2) MySQL datetime -> java.util.Date
 * 3) bigint -> Long，int -> Integer，varchar -> String
 */
@Data
@TableName("t_container")
public class ContainerDO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键 */
    @TableId(value = "container_id", type = IdType.AUTO)
    private Long containerId;

    /** 所属ID */
    private Long belongId;

    /** 货柜名称 */
    private String containerName;

    /** 芯片sn */
    private String chipSn;

    /** 芯片imei */
    private String chipImei;

    /** 二维码 */
    private String qrcode;

    /** 版本号 */
    private String version;

    /** 上个版本号 */
    private String prevVersion;

    /** 点位ID */
    private Long locationId;

    /** 0-运营中 1-维修中 */
    private Integer repairStatus;

    /** 格子状态 0 无货 1 满货 2 缺货 */
    private Integer cellStatus;

    /** 格子状态变更时间 */
    private Date cellStatusTime;

    /** 在线状态 0-离线 1-在线 */
    private Integer onlineStatus;

    /** 最后在线时间 */
    private Date onlineTime;

    /** 最后离线时间 */
    private Date offlineTime;

    /** 使用状态 0-启用:1-停用:2-未绑定 */
    private Integer useStatus;

    /** 货柜激活时间 */
    private Date useTime;

    /** 货柜类型code */
    private String typeCode;

    /** 货柜储物格数 */
    private Integer nums;

    /** 模板ID */
    private Long templateId;

    /** 代理id */
    private Long agentId;

    /** 网点ID */
    private Long siteId;

    /** 绑定的员工id */
    private Long staffId;

    /** 网点绑定时间 */
    private Date siteBindTime;

    /** 绑定时间 */
    private Date bindTime;

    /** 电量 */
    private Integer battleLevel;

    /** 电量状态 1-正常 0-低电 */
    private Integer battleStatus;

    /** 电量变更时间 */
    private Date updateBattleTime;

    /** 休眠状态 */
    private Integer sleepStatus;

    /** 信号强度 */
    private Integer rssi;

    /** 删除状态 0-未删除 1-已删除 */
    private Integer delFlag;

    /** 创建人ID */
    private Long creator;

    /** 创建人名称 */
    private String createName;

    /** 创建时间 */
    private Date createTime;

    /** 修改人ID */
    private Long updater;

    /** 修改人名称 */
    private String updateName;

    /** 修改时间 */
    private Date updateTime;

    /** 进盘状态 0 正在进 1 完全进 */
    private Integer inLimitStatus;

    /** 出盘状态 0 正在出 1 完全出 */
    private Integer outLimitStatus;

    /** 补货仓是否锁住 */
    private Integer lockStatus;

    /** 运行状态 1 正常 0 异常 */
    private Integer runtimeStatus;

    /** 异常错误 */
    private String runtimeError;
}
