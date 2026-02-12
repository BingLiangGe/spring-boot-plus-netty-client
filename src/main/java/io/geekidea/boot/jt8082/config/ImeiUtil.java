package io.geekidea.boot.jt8082.config;

public class ImeiUtil {

    /**
     * 将 15位 IMEI 转成 6 字节（对齐你服务端的实现）
     * 说明：你服务端是把 IMEI 压成 6字节（类似 BCD/自定义压缩）
     * 这里为了“完全对齐”，推荐你直接把服务端 ImeiUtil 原样复制到 simulator 工程里。
     *
     * ⚠️ 如果你 simulator 工程已经有 ImeiUtil，请直接复用，不要重复。
     */
    public static byte[] imeiToByte(String imei) {
        // ✅ 最稳妥：直接复制你服务端的 ImeiUtil.imeiToByte 实现
        // 这里给一个兜底实现：取后 12 位按 BCD 压缩成 6 字节
        String s = imei == null ? "" : imei.trim();
        if (s.length() < 12) {
            s = String.format("%12s", s).replace(' ', '0');
        } else if (s.length() > 12) {
            s = s.substring(s.length() - 12);
        }
        byte[] out = new byte[6];
        for (int i = 0; i < 6; i++) {
            int hi = s.charAt(i * 2) - '0';
            int lo = s.charAt(i * 2 + 1) - '0';
            out[i] = (byte) ((hi << 4) | (lo & 0x0F));
        }
        return out;
    }
}
