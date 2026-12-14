package com.example.rest;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.annotation.WebServlet;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

@WebServlet("/api/*")
public class MealApiServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String path = path(request);
        try {
            if ("/api/sessions".equals(path)) {
                login(request, response);
            } else if ("/api/offers".equals(path)) {
                requireRole(request, response, "MERCHANT");
                if (response.isCommitted()) return;
                createOffer(request, response);
            } else if ("/api/reservations".equals(path)) {
                requireRole(request, response, "STUDENT");
                if (response.isCommitted()) return;
                reserve(request, response);
            } else if ("/api/redemptions".equals(path)) {
                requireRole(request, response, "MERCHANT");
                if (response.isCommitted()) return;
                redeem(request, response);
            } else {
                JsonUtil.error(response, 404, "NOT_FOUND", "接口不存在。");
            }
        } catch (IllegalArgumentException exception) {
            JsonUtil.error(response, 400, "INVALID_REQUEST", exception.getMessage());
        } catch (SQLException exception) {
            getServletContext().log("Meal API database error", exception);
            JsonUtil.error(response, 500, "DATABASE_ERROR", "数据库操作失败。");
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String path = path(request);
        try {
            if ("/api/sessions/current".equals(path)) {
                currentSession(request, response);
                return;
            }
            if (!hasSession(request)) {
                JsonUtil.error(response, 401, "UNAUTHORIZED", "请先登录。");
                return;
            }
            String role = (String) request.getSession().getAttribute("role");
            if ("/api/offers".equals(path)) {
                String campus = value(request.getParameter("campus"));
                int maxWalk = intValue(request.getParameter("maxWalk"), 30);
                String diet = value(request.getParameter("diet"));
                JsonUtil.write(response, 200, payload("items", MealDatabase.listOffers(campus, maxWalk, diet)));
            } else if ("/api/reservations".equals(path) && "STUDENT".equals(role)) {
                long userId = userId(request);
                JsonUtil.write(response, 200, payload("items", MealDatabase.studentReservations(userId)));
            } else if ("/api/waitlist".equals(path) && "STUDENT".equals(role)) {
                long userId = userId(request);
                JsonUtil.write(response, 200, payload("items", MealDatabase.studentWaitlist(userId)));
            } else if ("/api/merchant/offers".equals(path) && "MERCHANT".equals(role)) {
                long userId = userId(request);
                JsonUtil.write(response, 200, payload("items", MealDatabase.merchantOffers(userId)));
            } else if ("/api/merchant/reservations".equals(path) && "MERCHANT".equals(role)) {
                long userId = userId(request);
                JsonUtil.write(response, 200, payload("items", MealDatabase.merchantReservations(userId)));
            } else if ("/api/admin/overview".equals(path) && "ADMIN".equals(role)) {
                JsonUtil.write(response, 200, MealDatabase.adminOverview());
            } else {
                JsonUtil.error(response, 404, "NOT_FOUND", "接口不存在。");
            }
        } catch (SQLException exception) {
            getServletContext().log("Meal API database error", exception);
            JsonUtil.error(response, 500, "DATABASE_ERROR", "数据库操作失败。");
        }
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String path = path(request);
        if (!hasSession(request)) {
            JsonUtil.error(response, 401, "UNAUTHORIZED", "请先登录。");
            return;
        }
        try {
            if ("/api/sessions/current".equals(path)) {
                request.getSession().invalidate();
                response.setStatus(204);
                return;
            }
            if (path.matches("/api/reservations/\\d+")
                    && "STUDENT".equals(request.getSession().getAttribute("role"))) {
                long id = Long.parseLong(path.substring(path.lastIndexOf('/') + 1));
                String result = MealDatabase.cancelReservation(userId(request), id);
                if ("CANCELLED".equals(result)) {
                    response.setStatus(204);
                } else {
                    JsonUtil.error(response, 409, result, "当前预约不能取消。");
                }
                return;
            }
            JsonUtil.error(response, 404, "NOT_FOUND", "接口不存在。");
        } catch (SQLException exception) {
            getServletContext().log("Meal API database error", exception);
            JsonUtil.error(response, 500, "DATABASE_ERROR", "数据库操作失败。");
        }
    }

    private void login(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException {
        Map<String, Object> body = JsonUtil.readBody(request);
        String username = JsonUtil.asString(body.get("username"));
        String password = JsonUtil.asString(body.get("password"));
        Map<String, Object> user = MealDatabase.authenticate(username, password);
        if (user == null) {
            JsonUtil.error(response, 401, "INVALID_CREDENTIALS", "用户名或密码错误。");
            return;
        }
        HttpSession old = request.getSession(false);
        if (old != null) old.invalidate();
        HttpSession session = request.getSession(true);
        session.setAttribute("userId", user.get("id"));
        session.setAttribute("username", user.get("username"));
        session.setAttribute("displayName", user.get("name"));
        session.setAttribute("role", user.get("role"));
        JsonUtil.write(response, 201, payload("user", user));
    }

    private void currentSession(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!hasSession(request)) {
            JsonUtil.error(response, 401, "UNAUTHORIZED", "请先登录。");
            return;
        }
        HttpSession session = request.getSession();
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", session.getAttribute("userId"));
        user.put("username", session.getAttribute("username"));
        user.put("name", session.getAttribute("displayName"));
        user.put("role", session.getAttribute("role"));
        JsonUtil.write(response, 200, payload("user", user));
    }

    private void createOffer(HttpServletRequest request, HttpServletResponse response)
            throws IOException, SQLException {
        Map<String, Object> body = JsonUtil.readBody(request);
        String title = required(body.get("title"));
        String description = value(JsonUtil.asString(body.get("description")));
        Long quantityValue = JsonUtil.asLong(body.get("quantity"));
        int quantity = quantityValue == null ? 0 : quantityValue.intValue();
        LocalDateTime start = parseTime(body.get("pickupStart"), LocalDateTime.now().plusMinutes(10));
        LocalDateTime deadline = parseTime(body.get("pickupDeadline"), LocalDateTime.now().plusHours(2));
        long id = MealDatabase.createOffer(userId(request), title, description, quantity,
                start, deadline, 10, value(JsonUtil.asString(body.get("dietaryTags"))));
        response.setHeader("Location", request.getContextPath() + "/api/offers/" + id);
        JsonUtil.write(response, 201, payload("id", id));
    }

    private void reserve(HttpServletRequest request, HttpServletResponse response)
            throws IOException, SQLException {
        Map<String, Object> body = JsonUtil.readBody(request);
        Long offerId = JsonUtil.asLong(body.get("offerId"));
        if (offerId == null) throw new IllegalArgumentException("offerId 必须为数字");
        boolean waitlist = Boolean.parseBoolean(String.valueOf(body.get("waitlist")));
        Map<String, Object> result = MealDatabase.reserve(userId(request), offerId, waitlist);
        int status = "RESERVED".equals(result.get("code")) ? 201
                : "WAITLISTED".equals(result.get("code")) ? 202 : 409;
        JsonUtil.write(response, status, result);
    }

    private void redeem(HttpServletRequest request, HttpServletResponse response)
            throws IOException, SQLException {
        Map<String, Object> body = JsonUtil.readBody(request);
        String code = required(body.get("code"));
        Map<String, Object> result = MealDatabase.redeem(userId(request), code);
        int status = "REDEEMED".equals(result.get("code")) ? 200 : 409;
        JsonUtil.write(response, status, result);
    }

    private void requireRole(HttpServletRequest request, HttpServletResponse response, String role)
            throws IOException {
        if (!hasSession(request)) {
            JsonUtil.error(response, 401, "UNAUTHORIZED", "请先登录。");
        } else if (!role.equals(request.getSession().getAttribute("role"))) {
            JsonUtil.error(response, 403, "FORBIDDEN", "当前角色无权访问该接口。");
        }
    }

    private boolean hasSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute("userId") != null;
    }

    private long userId(HttpServletRequest request) {
        return ((Number) request.getSession().getAttribute("userId")).longValue();
    }

    private String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private Map<String, Object> payload(String key, Object value) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(key, value);
        return payload;
    }

    private String required(Object value) {
        String result = JsonUtil.asString(value);
        if (result == null || result.isEmpty()) throw new IllegalArgumentException("缺少必填字段");
        return result;
    }

    private String value(String value) {
        return value == null ? "" : value.trim();
    }

    private int intValue(String value, int fallback) {
        try {
            return value == null || value.isEmpty() ? fallback : Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private LocalDateTime parseTime(Object value, LocalDateTime fallback) {
        String text = JsonUtil.asString(value);
        if (text == null || text.isEmpty()) return fallback;
        try {
            return LocalDateTime.parse(text);
        } catch (Exception exception) {
            throw new IllegalArgumentException("时间格式必须为 yyyy-MM-ddTHH:mm");
        }
    }
}
