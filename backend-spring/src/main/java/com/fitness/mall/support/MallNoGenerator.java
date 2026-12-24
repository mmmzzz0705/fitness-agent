package com.fitness.mall.support;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 商城单号生成：前缀 + 时间戳(yyyyMMddHHmmss) + 6 位随机数，唯一性由 DB 唯一索引兜底。
 */
public final class MallNoGenerator {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private MallNoGenerator() {
    }

    public static String orderNo() {
        return gen("MO");
    }

    public static String subOrderNo() {
        return gen("MS");
    }

    public static String payNo() {
        return gen("MP");
    }

    public static String refundNo() {
        return gen("MR");
    }

    private static String gen(String prefix) {
        return prefix + LocalDateTime.now().format(FMT)
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }
}
