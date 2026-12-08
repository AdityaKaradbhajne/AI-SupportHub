// Shared helpers for the admin and customer pages.
// Everything from the server is written with textContent (never innerHTML),
// so text typed by users can never inject HTML or scripts into a page.
(function () {
    "use strict";

    var SH = {};

    SH.token = sessionStorage.getItem("token");
    SH.role = sessionStorage.getItem("role");
    SH.email = sessionStorage.getItem("email") || "";

    // Only users with the right role may stay on a page
    SH.requireRole = function (role) {
        if (!SH.token || SH.role !== role) {
            window.location.href = "login.html";
            return false;
        }
        return true;
    };

    SH.$ = function (id) {
        return document.getElementById(id);
    };

    SH.el = function (tag, className, text) {
        var node = document.createElement(tag);
        if (className) { node.className = className; }
        if (text !== undefined && text !== null) { node.textContent = text; }
        return node;
    };

    SH.pretty = function (value) {
        return value ? String(value).replace(/_/g, " ") : "-";
    };

    SH.formatDate = function (value) {
        if (!value) { return "-"; }
        var date = new Date(value);
        return isNaN(date.getTime()) ? "-" : date.toLocaleString();
    };

    SH.PRIORITY_RANK = { LOW: 0, MEDIUM: 1, HIGH: 2, CRITICAL: 3 };

    SH.isDone = function (ticket) {
        return ticket.status === "RESOLVED" || ticket.status === "CLOSED";
    };

    SH.priorityBadge = function (priority) {
        return SH.el("span", "badge priority-" + String(priority || "").toLowerCase(), SH.pretty(priority));
    };

    SH.sentimentBadge = function (sentiment) {
        return SH.el("span", "badge sentiment-" + String(sentiment).toLowerCase(), SH.pretty(sentiment));
    };

    SH.statusBadge = function (status) {
        return SH.el("span", "badge status-" + String(status || "").toLowerCase(), SH.pretty(status));
    };

    // Calls the Spring Boot API with the stored token
    SH.api = async function (path, options) {
        options = options || {};

        var headers = { "Authorization": "Bearer " + SH.token };
        if (options.body !== undefined) {
            headers["Content-Type"] = "application/json";
        }

        var response = await fetch(API_BASE_URL + path, {
            method: options.method || "GET",
            headers: headers,
            body: options.body !== undefined ? JSON.stringify(options.body) : undefined
        });

        if (response.status === 401) {
            sessionStorage.clear();
            window.location.href = "login.html";
            throw new Error("Your session has expired. Please sign in again.");
        }

        var text = await response.text();
        var data = null;

        if (text) {
            try { data = JSON.parse(text); } catch (e) { data = text; }
        }

        if (!response.ok) {
            var message = null;
            if (data && typeof data === "object") { message = data.message || data.error; }
            if (typeof data === "string" && data) { message = data; }
            throw new Error(message || ("Request failed (HTTP " + response.status + ")"));
        }

        return data;
    };

    var toastTimer = null;

    SH.showToast = function (message, type) {
        var toast = SH.$("toast");
        if (!toast) { return; }
        toast.textContent = message;
        toast.className = "toast " + (type || "success");
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function () {
            toast.className = "toast hidden";
        }, 4000);
    };

    // Disable a button while its action runs
    SH.busy = async function (button, action) {
        if (button) { button.disabled = true; }
        try {
            await action();
        } finally {
            if (button) { button.disabled = false; }
        }
    };

    SH.logout = function () {
        sessionStorage.clear();
        window.location.href = "login.html";
    };

    window.SH = SH;
})();
