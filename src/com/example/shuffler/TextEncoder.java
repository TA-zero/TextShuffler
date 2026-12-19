package com.example.shuffler;

import java.nio.charset.Charset;

public class TextEncoder {

    public static String toMoxi(String input) {
        if (input == null || input.isEmpty()) return "";
        try {
            // UTF-8 字节 → 用 GBK 解码（产生乱码）[reference:4]
            byte[] utf8Bytes = input.getBytes(Charset.forName("UTF-8"));
            return new String(utf8Bytes, Charset.forName("GBK"));
        } catch (Exception e) {
            return input;
        }
    }

    public static String fromMoxi(String input) {
        if (input == null || input.isEmpty()) return "";
        try {
            // GBK 字节 → 用 UTF-8 解码（还原）[reference:5]
            byte[] gbkBytes = input.getBytes(Charset.forName("GBK"));
            return new String(gbkBytes, Charset.forName("UTF-8"));
        } catch (Exception e) {
            return input;
        }
    }
}