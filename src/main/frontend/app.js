const state = { user: null, offers: [], reservations: [], waitlist: [] };
const $ = (selector) => document.querySelector(selector);
const roleLabels = { STUDENT: "学生", MERCHANT: "商家", ADMIN: "管理员" };
const appBase = new URL(".", location.href).pathname.replace(/\/$/, "");

async function api(path, options = {}) {
    const response = await fetch(appBase + path, {
        credentials: "same-origin",
        ...options,
        headers: {
            Accept: "application/json",
            ...(options.body ? { "Content-Type": "application/json" } : {})
        }
    });
    if (response.status === 204) return null;
    const contentType = response.headers.get("content-type") || "";
    const data = contentType.includes("json") ? await response.json() : null;
    if (!response.ok) throw new Error(data?.message || "请求失败");
    return data;
}

function showMessage(text, error = false) {
    const box = $("#app-message");
    box.textContent = text;
    box.className = "message" + (error ? " error" : "");
    box.hidden = false;
}

function hideMessage() { $("#app-message").hidden = true; }

function formatTime(value) {
    if (!value) return "";
    return new Date(value).toLocaleString("zh-CN", { month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit" });
}

function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
}

function empty(text) { return element("p", "empty", text); }

function showLogin() {
    state.user = null;
    $("#app-view").hidden = true;
    $("#login-view").hidden = false;
}

async function boot() {
    try {
        const data = await api("/api/sessions/current");
        state.user = data.user;
        await enterApp();
    } catch {
        showLogin();
    }
}

async function enterApp() {
    $("#login-view").hidden = true;
    $("#app-view").hidden = false;
    $("#account-name").textContent = `${state.user.name} · ${state.user.username}`;
    $("#role-badge").textContent = roleLabels[state.user.role] || state.user.role;
    $("#student-view").hidden = state.user.role !== "STUDENT";
    $("#merchant-view").hidden = state.user.role !== "MERCHANT";
    $("#admin-view").hidden = state.user.role !== "ADMIN";
    if (state.user.role === "STUDENT") await loadStudent();
    if (state.user.role === "MERCHANT") await loadMerchant();
    if (state.user.role === "ADMIN") await loadAdmin();
}

async function loadStudent() {
    const campus = encodeURIComponent($("#campus").value);
    const maxWalk = encodeURIComponent($("#max-walk").value || "30");
    const diet = encodeURIComponent($("#diet").value || "");
    const [offers, reservations, waitlist] = await Promise.all([
        api(`/api/offers?campus=${campus}&maxWalk=${maxWalk}&diet=${diet}`),
        api("/api/reservations"),
        api("/api/waitlist")
    ]);
    state.offers = offers.items;
    state.reservations = reservations.items;
    state.waitlist = waitlist.items;
    renderStudent();
}

function renderStudent() {
    const grid = $("#offer-grid");
    grid.replaceChildren();
    if (!state.offers.length) grid.append(empty("当前没有符合取餐时间的餐食。"));
    const activeOfferIds = new Set(state.reservations.filter(r => r.status === "HELD").map(r => Number(r.offerId)));
    for (const offer of state.offers) {
        const card = element("article", "offer-card" + (offer.remainingQuantity <= 1 ? " low" : ""));
        const top = element("div", "offer-top");
        top.append(element("span", "", offer.merchantName), element("span", "", `${offer.walkMinutes} 分钟步行`));
        card.append(top, element("h3", "", offer.title), element("p", "", offer.description));
        const meta = element("div", "offer-meta");
        meta.append(element("div", "", `剩余 ${offer.remainingQuantity} 份 · ${offer.dietaryTags || "无标签"}`));
        meta.append(element("div", "", `最晚取餐 ${formatTime(offer.pickupDeadline)}`));
        const actions = element("div", "offer-actions");
        const reserve = element("button", "offer-action", activeOfferIds.has(Number(offer.id)) ? "已预约" : "立即预约");
        reserve.disabled = activeOfferIds.has(Number(offer.id));
        reserve.addEventListener("click", () => reserveOffer(offer.id, false, reserve));
        const wait = element("button", "offer-action wait", "加入候补");
        wait.addEventListener("click", () => reserveOffer(offer.id, true, wait));
        actions.append(reserve, wait);
        card.append(meta, actions);
        grid.append(card);
    }
    renderReservations();
    renderWaitlist();
}

function renderReservations() {
    const box = $("#reservation-list");
    box.replaceChildren();
    if (!state.reservations.length) box.append(empty("暂无预约记录。"));
    for (const r of state.reservations) {
        const item = element("article", "reservation" + (r.status !== "HELD" ? " expired" : ""));
        item.append(element("strong", "", r.title), element("small", "", `${r.merchantName} · ${r.campus}`));
        if (r.status === "HELD") item.append(element("span", "code", r.pickupCode));
        item.append(element("small", "", `状态 ${r.status} · 保留至 ${formatTime(r.holdExpiresAt)}`));
        if (r.status === "HELD") {
            const button = element("button", "drop-button", "取消预约");
            button.addEventListener("click", () => cancelReservation(r.id, button));
            item.append(button);
        }
        box.append(item);
    }
}

function renderWaitlist() {
    const box = $("#waitlist");
    box.replaceChildren();
    if (!state.waitlist.length) box.append(empty("暂无候补记录。"));
    for (const item of state.waitlist) {
        const node = element("div", "wait-item");
        node.append(element("strong", "", item.title), element("small", "", `${item.status} · ${item.note || "等待名额释放"}`));
        box.append(node);
    }
}

async function reserveOffer(offerId, waitlist, button) {
    button.disabled = true;
    try {
        const result = await api("/api/reservations", { method: "POST", body: JSON.stringify({ offerId, waitlist }) });
        showMessage(result.message + (result.pickupCode ? `，取餐码 ${result.pickupCode}` : ""));
        await loadStudent();
    } catch (error) {
        showMessage(error.message, true);
        button.disabled = false;
    }
}

async function cancelReservation(id, button) {
    button.disabled = true;
    try {
        await api(`/api/reservations/${id}`, { method: "DELETE" });
        showMessage("预约已取消，名额已按顺序递补。");
        await loadStudent();
    } catch (error) { showMessage(error.message, true); button.disabled = false; }
}

async function loadMerchant() {
    const [offers, reservations] = await Promise.all([
        api("/api/merchant/offers"), api("/api/merchant/reservations")
    ]);
    renderTable($("#merchant-offers"), ["餐食", "剩余", "最晚取餐", "状态"], offers.items.map(o => [o.title, `${o.remainingQuantity}/${o.totalQuantity}`, formatTime(o.pickupDeadline), o.status]));
    renderTable($("#merchant-reservations"), ["学生", "餐食", "取餐码", "状态", "保留至"], reservations.items.map(r => [r.studentName, r.title, r.pickupCode, r.status, formatTime(r.holdExpiresAt)]));
}

function renderTable(container, headers, rows) {
    container.replaceChildren();
    if (!rows.length) { container.append(empty("暂无数据。")); return; }
    const table = element("table");
    const head = element("thead");
    const hr = element("tr");
    headers.forEach(h => hr.append(element("th", "", h)));
    head.append(hr);
    const body = element("tbody");
    rows.forEach(row => {
        const tr = element("tr");
        row.forEach(value => tr.append(element("td", "", value ?? "")));
        body.append(tr);
    });
    table.append(head, body);
    container.append(table);
}

async function loadAdmin() {
    const data = await api("/api/admin/overview");
    const box = $("#admin-stats");
    box.replaceChildren();
    const labels = { users: "用户", merchants: "商家", offers: "餐食", reservations: "预约", picked: "已核销", expired: "已超时", waiting: "候补中" };
    Object.entries(labels).forEach(([key, label]) => {
        const stat = element("article", "stat");
        stat.append(element("span", "", label), element("strong", "", data[key] ?? 0));
        box.append(stat);
    });
}

$("#login-form").addEventListener("submit", async event => {
    event.preventDefault();
    $("#login-message").hidden = true;
    $("#login-button").disabled = true;
    try {
        const data = await api("/api/sessions", { method: "POST", body: JSON.stringify({ username: $("#username").value, password: $("#password").value }) });
        state.user = data.user;
        await enterApp();
    } catch (error) {
        const box = $("#login-message");
        box.textContent = error.message;
        box.className = "message error";
        box.hidden = false;
    } finally { $("#login-button").disabled = false; }
});

document.querySelectorAll("[data-account]").forEach(button => button.addEventListener("click", () => {
    $("#username").value = button.dataset.account;
    $("#password").value = "123456";
}));

$("#logout-button").addEventListener("click", async () => {
    try { await api("/api/sessions/current", { method: "DELETE" }); } finally { showLogin(); }
});

$("#filter-form").addEventListener("submit", async event => {
    event.preventDefault();
    hideMessage();
    try { await loadStudent(); } catch (error) { showMessage(error.message, true); }
});

$("#offer-form").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        await api("/api/offers", { method: "POST", body: JSON.stringify({
            title: $("#offer-title").value,
            description: $("#offer-description").value,
            quantity: Number($("#offer-quantity").value),
            dietaryTags: $("#offer-tags").value,
            pickupStart: $("#pickup-start").value,
            pickupDeadline: $("#pickup-deadline").value
        }) });
        event.target.reset();
        setDefaultTimes();
        showMessage("餐食已发布。");
        await loadMerchant();
    } catch (error) { showMessage(error.message, true); }
});

$("#redeem-form").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        const result = await api("/api/redemptions", { method: "POST", body: JSON.stringify({ code: $("#redeem-code").value }) });
        showMessage(`${result.message}：${result.title}`);
        $("#redeem-code").value = "";
        await loadMerchant();
    } catch (error) { showMessage(error.message, true); }
});

function setDefaultTimes() {
    const now = new Date();
    const deadline = new Date(now.getTime() + 2 * 60 * 60 * 1000);
    const local = d => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0,16);
    $("#pickup-start").value = local(now);
    $("#pickup-deadline").value = local(deadline);
}

setDefaultTimes();
boot();
window.setInterval(() => {
    if (state.user?.role === "STUDENT") loadStudent().catch(() => {});
    if (state.user?.role === "MERCHANT") loadMerchant().catch(() => {});
    if (state.user?.role === "ADMIN") loadAdmin().catch(() => {});
}, 10000);
