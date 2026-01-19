
1、客户端是如何建立连接的、是需要先把设备绑定好、还是在模拟客户端时可以一边创建、一边连接, 是每次都新建。还是一次性初始化好。客户端每次连接时从数据拿,固定连拿到指定规则的连接还是随机连接。

2、分批执行操作 10、20、30 、100、500、1000、2000、3000、4000、5000、10000、20000等。然后分别对应的服务器性能等、需要列一个对应的表格等。

2、建立通信之后、需要做以下操作。
开/关补货门、出货门控制、设备重置、版本查询、Ping 操作、然后查看服务器对应的性能与版本分析等。

3、需要在*.yml当中指定对应的netty服务器端口,然后建立通信连接。

4、建立连接之后、能看到系列操作。

5、设备断开之后、需要维持几秒中的活跃度、进行重连。

6、其它问题、需要进一步的研究一下代码、然后才知道怎么详细的去写模拟代码。



二、

1、连接上之后、需要做一系列事情。包括设备的认证、心跳等、然后不同的设备需要做不同的事情。



import java.nio.charset.Charset;

/**
* @Author: peter
* @Date: 2025-01-10
* @Description: JT808协议参数集合
* @Version: 1.0
  */
  public class JT808Const {
  //默认字符集为GBK
  public static final Charset DEFAULT_CHARSET = Charset.forName("GBK");
  //消息分隔符
  public static final byte PKG_DELIMITER = 0x7e;
  // 终端应答
  public static final short TERMINAL_RESP_COMMON = 0x0001; //终端通用应答
  // 终端消息分类
  public static final short TERMINAL_MSG_HEARTBEAT = 0x0002; //心跳
  public static final short TERMINAL_MSG_REGISTER = 0x0100; //注册
  public static final short TERMINAL_MSG_LOGOUT = 0x0003;//注销
  public static final short TERMINAL_MSG_AUTH = 0x0102;//鉴权
  public static final short TERMINAL_MSG_LOCATION = 0x0200;//位置

  public static final short TERMINAL_MSG_REPORT = (short) 0x0900;//上报
  public static final short TERMINAL_MSG_TRANS = (short) 0x8900;//下发
  //服务器应答
  public static final short SERVER_RESP_COMMON = (short) 0x8001;//通用应答
  public static final short SERVER_RESP_REGISTER = (short) 0x8100;//注册应答
  }

  
  生成的客户端需要跟数据库当中的设备一致呀。（是创建时生成、还是先生成、然后从数据当中去取、然后建立连接）、然后开始做事情。


  




明天晚上分析整个后台以及设备代码。

