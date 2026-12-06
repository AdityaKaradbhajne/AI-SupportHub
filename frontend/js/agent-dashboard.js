// Agent dashboard: ticket queue, claim, reply, status and priority updates.
// All server data is written to the page with textContent (never innerHTML),
// so ticket text typed by customers cannot inject HTML or scripts.
(function () {
    "use strict";

    var token = sessionStorage.getItem("token");
    var role = sessionStorage.getItem("role");
    var myEmail = (sessionStorage.getItem("email") || "").toLowerCase();

    // Only logged-in agents may use this page
    if (!token || role !== "AGENT") {
        window.location.href = "login.html";
        return;
    }

    var STATUSES = ["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"];
    var PRIORITIES = ["LOW", "MEDIUM", "HIGH", "CRITICAL"];
    var REFRESH_MS = 30000;

    var queue = [];      // unassigned + my active tickets (from /tickets/queue)
    var assigned = [];   // everything assigned to me (from /tickets/assigned)
    var activeTab = "all";
    var current = null;  // ticket shown in the drawer
    var draft = "";      // reply text typed by the agent

    // ---------- small helpers ----------

    function $(id) {
        return document.getElementById(id);
    }

    function el(tag, className, text) {
        var node = document.createElement(tag);
        if (className) { node.className = className; }
        if (text !== undefined && text !== null) { node.textContent = text; }
        return node;
    }

    function pretty(value) {
        return value ? String(value).replace(/_/g, " ") : "-";
    }

    function formatDate(value) {
        if (!value) { return "-"; }
        var date = new Date(value);
        return isNaN(date.getTime()) ? "-" : date.toLocaleString();
    }

    function isMine(ticket) {
        return !!ticket.assignedToEmail
            && ticket.assignedToEmail.toLowerCase() === myEmail;
    }

    function isDone(ticket) {
        return ticket.status === "RESOLVED" || ticket.status === "CLOSED";
    }

    function priorityBadge(priority) {
        var badge = el("span", "badge priority-" + String(priority || "").toLowerCase(), pretty(priority));
        return badge;
    }

    function sentimentBadge(sentiment) {
        return el("span", "badge sentiment-" + String(sentiment).toLowerCase(), pretty(sentiment));
    }

    // ---------- server calls ----------

    async function api(path, options) {
        options = options || {};

        var headers = { "Authorization": "Bearer " + token };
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
    }

    var toastTimer = null;

    function showToast(message, type) {
        var toast = $("toast");
        toast.textContent = message;
        toast.className = "toast " + (type || "success");
        clearTimeout(toastTimer);
        toastTimer = setTimeout(function () {
            toast.className = "toast hidden";
        }, 4000);
    }

    // Disable a button while an action is running
    async function busy(button, action) {
        if (button) { button.disabled = true; }
        try {
            await action();
        } finally {
            if (button) { button.disabled = false; }
        }
    }

    // ---------- loading and the ticket list ----------

    async function loadData(silent) {
        try {
            var results = await Promise.all([
                api("/tickets/queue"),
                api("/tickets/assigned")
            ]);
            queue = Array.isArray(results[0]) ? results[0] : [];
            assigned = Array.isArray(results[1]) ? results[1] : [];
            renderStats();
            renderTable();
        } catch (error) {
            if (!silent) {
                showToast(error.message, "error");
                var body = $("ticketTableBody");
                body.textContent = "";
                var row = el("tr", "empty-row");
                var cell = el("td", null, "Unable to load tickets. Please try again.");
                cell.colSpan = 8;
                row.appendChild(cell);
                body.appendChild(row);
            }
        }
    }

    function renderStats() {
        $("statQueue").textContent = queue.length;
        $("statUnclaimed").textContent = queue.filter(function (t) { return !t.assignedToEmail; }).length;
        $("statMine").textContent = queue.filter(isMine).length;
        $("statCritical").textContent = queue.filter(function (t) { return t.priority === "CRITICAL"; }).length;
    }

    function visibleTickets() {
        if (activeTab === "unclaimed") {
            return queue.filter(function (t) { return !t.assignedToEmail; });
        }
        if (activeTab === "mine") {
            return queue.filter(isMine);
        }
        if (activeTab === "done") {
            return assigned.filter(isDone).sort(function (a, b) {
                return new Date(b.updatedAt || 0) - new Date(a.updatedAt || 0);
            });
        }
        return queue;
    }

    function renderTable() {
        var body = $("ticketTableBody");
        var tickets = visibleTickets();

        body.textContent = "";

        if (tickets.length === 0) {
            var emptyRow = el("tr", "empty-row");
            var emptyCell = el("td", null, "No tickets in this view.");
            emptyCell.colSpan = 8;
            emptyRow.appendChild(emptyCell);
            body.appendChild(emptyRow);
            return;
        }

        tickets.forEach(function (ticket) {
            var row = el("tr", "ticket-row");
            if (current && current.id === ticket.id) { row.classList.add("selected"); }

            row.appendChild(el("td", null, ticket.id));
            row.appendChild(el("td", null, ticket.title));

            var priorityCell = el("td");
            priorityCell.appendChild(priorityBadge(ticket.priority));
            row.appendChild(priorityCell);

            var aiCell = el("td");
            if (ticket.aiSentiment) { aiCell.appendChild(sentimentBadge(ticket.aiSentiment)); }
            if (ticket.aiEscalated) {
                aiCell.appendChild(document.createTextNode(" "));
                aiCell.appendChild(el("span", "badge badge-escalated", "Escalated"));
            }
            if (!ticket.aiSentiment && !ticket.aiEscalated) { aiCell.textContent = "-"; }
            row.appendChild(aiCell);

            row.appendChild(el("td", "status-text", pretty(ticket.status)));

            var assignedCell = el("td");
            if (!ticket.assignedToEmail) {
                assignedCell.appendChild(el("span", "badge badge-unclaimed", "Unclaimed"));
            } else if (isMine(ticket)) {
                assignedCell.appendChild(el("span", "badge badge-mine", "Me"));
            } else {
                assignedCell.textContent = ticket.assignedToName || ticket.assignedToEmail;
            }
            row.appendChild(assignedCell);

            row.appendChild(el("td", null, formatDate(ticket.createdAt)));

            var actionCell = el("td");
            if (!ticket.assignedToEmail) {
                var claimButton = el("button", "small-button", "Claim");
                claimButton.type = "button";
                claimButton.addEventListener("click", function (event) {
                    event.stopPropagation();
                    busy(claimButton, function () { return claimTicket(ticket.id, true); });
                });
                actionCell.appendChild(claimButton);
            } else {
                var openButton = el("button", "small-button secondary", "Open");
                openButton.type = "button";
                actionCell.appendChild(openButton);
            }
            row.appendChild(actionCell);

            row.addEventListener("click", function () { openDrawer(ticket); });

            body.appendChild(row);
        });
    }

    // ---------- actions ----------

    async function claimTicket(ticketId, openAfter) {
        try {
            var updated = await api("/tickets/" + ticketId + "/claim", { method: "PATCH" });
            showToast("Ticket #" + ticketId + " is now assigned to you.", "success");
            await loadData(true);
            if (openAfter || (current && current.id === ticketId)) {
                openDrawer(updated);
            }
        } catch (error) {
            showToast(error.message, "error");
            await loadData(true); // somebody else may have claimed it
        }
    }

    async function changeStatus(status) {
        if (status === current.status) {
            showToast("The status is already " + pretty(status) + ".", "error");
            return;
        }
        try {
            var updated = await api("/tickets/" + current.id + "/status", {
                method: "PATCH",
                body: { status: status }
            });
            current = updated;
            showToast("Status changed to " + pretty(status) + ".", "success");
            await loadData(true);
            renderDrawer();
            loadConversation();
        } catch (error) {
            showToast(error.message, "error");
        }
    }

    async function changePriority(priority) {
        if (priority === current.priority) {
            showToast("The priority is already " + pretty(priority) + ".", "error");
            return;
        }
        try {
            var updated = await api("/tickets/" + current.id + "/priority", {
                method: "PATCH",
                body: { priority: priority }
            });
            current = updated;
            showToast("Priority changed to " + pretty(priority) + ".", "success");
            await loadData(true);
            renderDrawer();
            loadConversation();
        } catch (error) {
            showToast(error.message, "error");
        }
    }

    async function sendReply() {
        var text = draft.trim();
        if (!text) {
            showToast("Please write a reply first.", "error");
            return;
        }
        try {
            await api("/tickets/" + current.id + "/comments", {
                method: "POST",
                body: { content: text }
            });
            draft = "";
            var box = $("replyBox");
            if (box) { box.value = ""; }
            showToast("Reply sent.", "success");
            loadConversation();
        } catch (error) {
            showToast(error.message, "error");
        }
    }

    // ---------- drawer ----------

    function openDrawer(ticket) {
        if (!current || current.id !== ticket.id) { draft = ""; }
        current = ticket;
        renderDrawer();
        renderTable();
        $("drawer").classList.remove("hidden");
        $("drawerOverlay").classList.remove("hidden");
        $("drawer").setAttribute("aria-hidden", "false");
        loadConversation();
    }

    function closeDrawer() {
        current = null;
        draft = "";
        $("drawer").classList.add("hidden");
        $("drawerOverlay").classList.add("hidden");
        $("drawer").setAttribute("aria-hidden", "true");
        renderTable();
    }

    function section(title) {
        var wrapper = el("section", "drawer-section");
        if (title) { wrapper.appendChild(el("h3", null, title)); }
        return wrapper;
    }

    function metaItem(list, label, value) {
        var box = el("div");
        box.appendChild(el("dt", null, label));
        box.appendChild(el("dd", null, value));
        list.appendChild(box);
    }

    function makeSelect(options, selected) {
        var select = el("select");
        options.forEach(function (option) {
            var item = el("option", null, pretty(option));
            item.value = option;
            if (option === selected) { item.selected = true; }
            select.appendChild(item);
        });
        return select;
    }

    function renderDrawer() {
        var ticket = current;
        var body = $("drawerBody");
        body.textContent = "";

        $("drawerTitle").textContent = "Ticket #" + ticket.id;

        // Title and badges
        body.appendChild(el("h3", null, ticket.title));
        body.lastChild.style.marginBottom = "10px";

        var badges = el("div", "badge-row");
        badges.appendChild(priorityBadge(ticket.priority));
        badges.appendChild(el("span", "badge sentiment-neutral", pretty(ticket.status)));
        if (!ticket.assignedToEmail) {
            badges.appendChild(el("span", "badge badge-unclaimed", "Unclaimed"));
        } else if (isMine(ticket)) {
            badges.appendChild(el("span", "badge badge-mine", "Assigned to me"));
        }
        if (ticket.aiEscalated) {
            badges.appendChild(el("span", "badge badge-escalated", "AI escalated"));
        }
        body.appendChild(badges);

        // Details
        var details = section("Details");
        var list = el("dl", "meta-grid");
        metaItem(list, "Customer", (ticket.createdByName || "-") + (ticket.createdByEmail ? " (" + ticket.createdByEmail + ")" : ""));
        metaItem(list, "Category", pretty(ticket.category));
        metaItem(list, "Created", formatDate(ticket.createdAt));
        metaItem(list, "Last updated", formatDate(ticket.updatedAt));
        metaItem(list, "Assigned to", ticket.assignedToName || ticket.assignedToEmail || "Unclaimed");
        details.appendChild(list);
        body.appendChild(details);

        var descriptionSection = section("Description");
        descriptionSection.appendChild(el("div", "description-box", ticket.description));
        body.appendChild(descriptionSection);

        // AI analysis
        var ai = section("AI analysis");
        var hasAi = ticket.aiSentiment || ticket.aiSuggestedResponse
            || (ticket.aiConfidence !== null && ticket.aiConfidence !== undefined);

        if (!hasAi) {
            ai.appendChild(el("p", "muted", "AI analysis is not available for this ticket (the AI service may have been offline)."));
        } else {
            var card = el("div", "ai-card");
            var line = el("div", "ai-line");
            if (ticket.aiSentiment) {
                line.appendChild(document.createTextNode("Sentiment:"));
                line.appendChild(sentimentBadge(ticket.aiSentiment));
            }
            if (ticket.aiConfidence !== null && ticket.aiConfidence !== undefined) {
                line.appendChild(document.createTextNode("Confidence: " + Math.round(ticket.aiConfidence * 100) + "%"));
            }
            card.appendChild(line);

            if (ticket.aiSuggestedResponse) {
                card.appendChild(el("div", "ai-reply", ticket.aiSuggestedResponse));
                if (isMine(ticket)) {
                    var useButton = el("button", "small-button secondary", "Use as reply draft");
                    useButton.type = "button";
                    useButton.addEventListener("click", function () {
                        draft = ticket.aiSuggestedResponse;
                        var box = $("replyBox");
                        if (box) { box.value = draft; box.focus(); }
                        showToast("AI draft inserted. Review and edit it before sending.", "success");
                    });
                    card.appendChild(useButton);
                }
            }
            ai.appendChild(card);
        }
        body.appendChild(ai);

        if (!isMine(ticket)) {
            // Unclaimed ticket: only claiming is possible
            var claimSection = section("Take this ticket");
            claimSection.appendChild(el("div", "notice", "Claim this ticket to reply, change its status or priority, and see its history."));
            var claimButton = el("button", "small-button", "Claim ticket");
            claimButton.type = "button";
            claimButton.addEventListener("click", function () {
                busy(claimButton, function () { return claimTicket(ticket.id, true); });
            });
            claimSection.appendChild(claimButton);
            body.appendChild(claimSection);
            return;
        }

        // Manage
        var manage = section("Manage ticket");

        var statusRow = el("div", "control-row");
        statusRow.appendChild(el("label", null, "Status"));
        var statusSelect = makeSelect(STATUSES, ticket.status);
        statusRow.appendChild(statusSelect);
        var statusButton = el("button", "small-button", "Update");
        statusButton.type = "button";
        statusButton.addEventListener("click", function () {
            busy(statusButton, function () { return changeStatus(statusSelect.value); });
        });
        statusRow.appendChild(statusButton);
        manage.appendChild(statusRow);

        var priorityRow = el("div", "control-row");
        priorityRow.appendChild(el("label", null, "Priority"));
        var prioritySelect = makeSelect(PRIORITIES, ticket.priority);
        priorityRow.appendChild(prioritySelect);
        var priorityButton = el("button", "small-button", "Update");
        priorityButton.type = "button";
        priorityButton.addEventListener("click", function () {
            busy(priorityButton, function () { return changePriority(prioritySelect.value); });
        });
        priorityRow.appendChild(priorityButton);
        manage.appendChild(priorityRow);
        body.appendChild(manage);

        // Conversation
        var conversation = section("Conversation");
        var commentsBox = el("div");
        commentsBox.id = "commentsBox";
        commentsBox.appendChild(el("p", "muted", "Loading conversation..."));
        conversation.appendChild(commentsBox);

        var replyBox = el("textarea", "reply-box");
        replyBox.id = "replyBox";
        replyBox.placeholder = "Write a reply to the customer...";
        replyBox.value = draft;
        replyBox.addEventListener("input", function () { draft = replyBox.value; });
        conversation.appendChild(replyBox);

        var sendButton = el("button", "small-button", "Send reply");
        sendButton.type = "button";
        sendButton.addEventListener("click", function () {
            busy(sendButton, sendReply);
        });
        conversation.appendChild(sendButton);
        body.appendChild(conversation);

        // History
        var history = section("History");
        var historyBox = el("div");
        historyBox.id = "historyBox";
        historyBox.appendChild(el("p", "muted", "Loading history..."));
        history.appendChild(historyBox);
        body.appendChild(history);
    }

    // ---------- comments and history ----------

    function renderComment(comment, isReply) {
        var item = el("div", isReply ? "comment reply" : "comment");
        item.appendChild(el("div", "comment-meta", (comment.authorName || "Unknown") + " · " + formatDate(comment.createdAt)));
        item.appendChild(el("div", "comment-text", comment.content));
        return item;
    }

    function describeHistory(entry) {
        var from = entry.oldValue ? pretty(entry.oldValue) : "-";
        var to = entry.newValue ? pretty(entry.newValue) : "-";

        switch (entry.action) {
            case "TICKET_CREATED": return "Ticket created";
            case "STATUS_UPDATED": return "Status: " + from + " → " + to;
            case "PRIORITY_UPDATED": return "Priority: " + from + " → " + to;
            case "AGENT_ASSIGNED": return "Assigned: " + from + " → " + to;
            case "AI_PRIORITY_RAISED": return "AI raised priority: " + from + " → " + to;
            default: return pretty(entry.action) + (entry.newValue ? ": " + to : "");
        }
    }

    async function loadConversation() {
        if (!current || !isMine(current)) { return; }
        var ticketId = current.id;

        try {
            var comments = await api("/tickets/" + ticketId + "/comments");
            var box = $("commentsBox");
            if (!box || !current || current.id !== ticketId) { return; }

            box.textContent = "";
            if (!Array.isArray(comments) || comments.length === 0) {
                box.appendChild(el("p", "muted", "No messages yet."));
            } else {
                comments.forEach(function (comment) {
                    box.appendChild(renderComment(comment, false));
                    (comment.replies || []).forEach(function (reply) {
                        box.appendChild(renderComment(reply, true));
                    });
                });
            }
        } catch (error) {
            var failedBox = $("commentsBox");
            if (failedBox) { failedBox.textContent = "Unable to load the conversation: " + error.message; }
        }

        try {
            var entries = await api("/tickets/" + ticketId + "/history");
            var historyBox = $("historyBox");
            if (!historyBox || !current || current.id !== ticketId) { return; }

            historyBox.textContent = "";
            if (!Array.isArray(entries) || entries.length === 0) {
                historyBox.appendChild(el("p", "muted", "No history yet."));
            } else {
                entries.forEach(function (entry) {
                    var item = el("div", "history-item");
                    item.appendChild(el("span", null, describeHistory(entry) + (entry.changedByName ? " (" + entry.changedByName + ")" : "")));
                    item.appendChild(el("time", null, formatDate(entry.createdAt)));
                    historyBox.appendChild(item);
                });
            }
        } catch (error) {
            var failedHistory = $("historyBox");
            if (failedHistory) { failedHistory.textContent = "Unable to load the history: " + error.message; }
        }
    }

    // ---------- page setup ----------

    var agentName = (sessionStorage.getItem("email") || "Agent").split("@")[0];
    $("agentName").textContent = agentName;
    $("agentEmail").textContent = sessionStorage.getItem("email") || "";
    $("profileAvatar").textContent = agentName.charAt(0).toUpperCase();

    $("logoutButton").addEventListener("click", function () {
        sessionStorage.clear();
        window.location.href = "login.html";
    });

    $("refreshButton").addEventListener("click", function () {
        loadData(false).then(function () { showToast("Queue refreshed.", "success"); });
    });

    $("drawerClose").addEventListener("click", closeDrawer);
    $("drawerOverlay").addEventListener("click", closeDrawer);
    document.addEventListener("keydown", function (event) {
        if (event.key === "Escape" && current) { closeDrawer(); }
    });

    $("tabBar").addEventListener("click", function (event) {
        var tab = event.target.closest(".tab");
        if (!tab) { return; }
        activeTab = tab.getAttribute("data-tab");
        Array.prototype.forEach.call(document.querySelectorAll(".tab"), function (item) {
            item.classList.toggle("active", item === tab);
        });
        renderTable();
    });

    loadData(false);

    // Keep the queue fresh while the page is visible
    setInterval(function () {
        if (!document.hidden) { loadData(true); }
    }, REFRESH_MS);

})();
/**
 * 
 */