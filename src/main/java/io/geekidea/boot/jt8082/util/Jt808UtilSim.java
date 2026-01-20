package io.geekidea.boot.jt8082.util;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * 适配你服务端 JT808Util / 转义规则：
 * - XOR：对 ByteBuf [readerIndex, writerIndex) 全部字节异或
 * - 转义：0x7E->7D02, 0x7D->7D01
 * - 终端号：6字节 BCD（取 imei 最后 12 位，不够左补0）
 */
public final class Jt808UtilSim {

    private Jt808UtilSim() {}

    public static byte xorSum(ByteBuf bb) {
        byte cs = 0;
        int start = bb.readerIndex();
        int end = bb.writerIndex();
        for (int i = start; i < end; i++) {
            cs ^= bb.getByte(i);
        }
        return cs;
    }

    public static byte[] escape(ByteBuf raw) {
        byte[] src = ByteBufUtil.getBytes(raw, raw.readerIndex(), raw.readableBytes(), false);
        List<Byte> out = new ArrayList<>(src.length + 16);

        for (byte b : src) {
            if (b == (byte) 0x7E) {
                out.add((byte) 0x7D);
                out.add((byte) 0x02);
            } else if (b == (byte) 0x7D) {
                out.add((byte) 0x7D);
                out.add((byte) 0x01);
            } else {
                out.add(b);
            }
        }

        byte[] arr = new byte[out.size()];
        for (int i = 0; i < out.size(); i++) arr[i] = out.get(i);
        return arr;
    }

    public static byte[] imeiToPhoneBCD6(String imei) {
        String digits = imei == null ? "" : imei.replaceAll("\\D", "");
        // 取最后 12 位
        if (digits.length() >= 12) {
            digits = digits.substring(digits.length() - 12);
        } else {
            digits = String.format("%012d", digits.isEmpty() ? 0 : Long.parseLong(digits));
        }
        return bcd(digits);
    }

    private static byte[] bcd(String digits) {
        if ((digits.length() & 1) == 1) digits = "0" + digits;
        byte[] out = new byte[digits.length() / 2];
        for (int i = 0; i < digits.length(); i += 2) {
            int high = digits.charAt(i) - '0';
            int low = digits.charAt(i + 1) - '0';
            out[i / 2] = (byte) ((high << 4) | low);
        }
        return out;
    }
}
