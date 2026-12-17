package com.flashlink.common.util;

import cn.hutool.core.lang.hash.MurmurHash;

/**
 * 短链编码工具类：MurmurHash3 + Base62
 */
public class ShortCodeUtil {

    private static final char[] BASE62_CHARS =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();

    private static final int BASE = 62;
    private static final int FIXED_LENGTH = 6;

    /**
     * 将输入文本压缩为固定 6 位以上（通常 6 位）Base62 短码
     */
    public static String generateShortCode(String originUrl) {
        int hash32 = MurmurHash.hash32(originUrl);
        // 转为无符号 32 位整数（0 ~ 42.9 亿），避免负数
        long num = Integer.toUnsignedLong(hash32);
        return toBase62(num);
    }

    private static String toBase62(long num) {
        StringBuilder sb = new StringBuilder();
        while (num > 0) {
            sb.append(BASE62_CHARS[(int) (num % BASE)]);
            num /= BASE;
        }
        while (sb.length() < FIXED_LENGTH) {
            sb.append('0');
        }
        return sb.reverse().toString();
    }
}
