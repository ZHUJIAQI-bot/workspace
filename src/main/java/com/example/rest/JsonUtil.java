package com.example.rest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Type;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

final class JsonUtil {

    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    private static final Type MAP_TYPE =
            new TypeToken<Map<String, Object>>() { }.getType();

    private JsonUtil() {
    }

    static Map<String, Object> readBody(HttpServletRequest request) throws IOException {
        request.setCharacterEncoding("UTF-8");
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = request.getReader()) {
            char[] buffer = new char[1024];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                body.append(buffer, 0, read);
            }
        }

        if (body.toString().trim().isEmpty()) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        Map<String, Object> data = GSON.fromJson(body.toString(), MAP_TYPE);
        if (data == null) {
            throw new IllegalArgumentException("请求体必须是 JSON 对象");
        }
        return data;
    }

    static void write(HttpServletResponse response, int status, Object payload)
            throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        try (PrintWriter writer = response.getWriter()) {
            GSON.toJson(payload, writer);
        }
    }

    static void error(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("code", code);
        payload.put("message", message);
        write(response, status, payload);
    }

    static void methodNotAllowed(HttpServletResponse response) throws IOException {
        error(response, 405, "METHOD_NOT_ALLOWED", "该资源不支持当前 HTTP 方法。");
    }

    static Long asLong(Object value) {
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.valueOf(((String) value).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    static String asString(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }
}
