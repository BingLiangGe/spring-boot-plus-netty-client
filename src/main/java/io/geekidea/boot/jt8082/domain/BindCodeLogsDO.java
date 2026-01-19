package io.geekidea.boot.jt8082.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * tl_device_bind_record 绑定日志表（可选）
 */
@Data
@TableName("tl_device_bind_record")
public class BindCodeLogsDO {

 @TableId(value = "id", type = IdType.AUTO)
 private Long id;

 private String qrCode;
 private String imei;
 private String sn;

 /**
  * 操作类型 1-绑定 2-解绑 3-停用
  */
 private Integer operateType;

 private String remark;

 private Long creator;
 private String createName;
 private Date createTime;

 private Long updater;
 private String updateName;
 private Date updateTime;
}
