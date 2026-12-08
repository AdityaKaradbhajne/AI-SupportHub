// Admin dashboard: summary, all tickets, assign to agents, status/priority, delete.
(function () {
    "use strict";

    if (!SH.requireRole("ADMIN")) { return; }

    var $ = SH.$, el = SH.el, pretty = SH.pretty, formatDate = SH.formatDate, api = SH.api;

    var STATUSES = ["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"];
    var PRIORITIES = ["LOW", "MEDIUM", "HIGH", "CRITICAL"];
    var REFRESH_MS = 30000;

    var tickets = [];
    var agents = [];
    var summary = null;
    var current = null;   // ticket shown in the drawer
    var confirmingDelete = false;

    // ---------- loading ----------

    async function loadAll(silent) {
        try {
            var results = await Promise.all([
                api("/tickets"),
                api("/admin/dashboard/summary"),
                api("/admin/agents")
            ]);
            tickets = Array.isArray(results[0]) ? results[0] : [];
            summary = results[1];
            agents = Array.isArray(results[2]) ? results[2] : [];
            renderSummary();
            renderTable();
        } catch (error) {
            if (!silent) {
                SH.showToast(error.message, "error");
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

    // ---------- summary ----------

    function renderBars(containerId, counts, total, colorByName) {
        var box = $(containerId);
        box.textContent = "";

        Object.keys(counts).forEach(function (name) {
            var count = counts[name];
            var percent = total > 0 ? Math.round((count / total) * 100) : 0;

            var row = el("div", "bar-row");
            row.appendChild(el("span", null, pretty(name)));

            var track = el("div", "bar-track");
            var fill = el("div", colorByName ? "bar-fill priority-" + name.toLowerCase() : "bar-fill");
            fill.style.width = percent + "%";
            track.appendChild(fill);
            row.appendChild(track);

            row.appendChild(el("span", "bar-count", count));
            box.appendChild(row);
        });
    }

    function renderSummary() {
        if (!summary) { return; }
        var byStatus = summary.ticketsByStatus || {};
        var byPriority = summary.ticketsByPriority || {};

        $("sTotal").textContent = summary.totalTickets;
        $("sUnassigned").textContent = summary.unassignedTickets;
        $("sEscalated").textContent = summary.aiEscalatedTickets;
        $("sOpen").textContent = byStatus.OPEN !== undefined ? byStatus.OPEN : 0;
        $("sProgress").textContent = byStatus.IN_PROGRESS !== undefined ? byStatus.IN_PROGRESS : 0;

        renderBars("priorityBars", byPriority, summary.totalTickets, true);
        renderBars("statusBars", byStatus, summary.totalTickets, false);
    }

    // ---------- table ----------

    function filteredTickets() {
        var status = $("filterStatus").value;
        var priority = $("filterPriority").value;
        var search = $("filterSearch").value.trim().toLowerCase();
        var unassignedOnly = $("filterUnassigned").checked;

        return tickets.filter(function (t) {
            if (status && t.status !== status) { return false; }
            if (priority && t.priority !== priority) { return false; }
            if (unassignedOnly && t.assignedToEmail) { return false; }
            if (search) {
                var haystack = (t.id + " " + (t.title || "") + " " + (t.createdByName || "") + " " + (t.createdByEmail || "")).toLowerCase();
                if (haystack.indexOf(search) === -1) { return false; }
            }
            return true;
        }).sort(function (a, b) {
            // active tickets first, most urgent first, oldest first
            var doneA = SH.isDone(a) ? 1 : 0, doneB = SH.isDone(b) ? 1 : 0;
            if (doneA !== doneB) { return doneA - doneB; }
            var rankA = SH.PRIORITY_RANK[a.priority] || 0, rankB = SH.PRIORITY_RANK[b.priority] || 0;
            if (rankA !== rankB) { return rankB - rankA; }
            return new Date(a.createdAt || 0) - new Date(b.createdAt || 0);
        });
    }

    function renderTable() {
        var body = $("ticketTableBody");
        var list = filteredTickets();

        $("countText").textContent = "Showing " + list.length + " of " + tickets.length + " tickets";
        body.textContent = "";

        if (list.length === 0) {
            var emptyRow = el("tr", "empty-row");
            var emptyCell = el("td", null, "No tickets match the filters.");
            emptyCell.colSpan = 8;
            emptyRow.appendChild(emptyCell);
            body.appendChild(emptyRow);
            return;
        }

        list.forEach(function (ticket) {
            var row = el("tr", "ticket-row");
            if (current && current.id === ticket.id) { row.classList.add("selected"); }

            row.appendChild(el("td", null, ticket.id));
            row.appendChild(el("td", null, ticket.title));
            row.appendChild(el("td", null, ticket.createdByName || ticket.createdByEmail || "-"));

            var priorityCell = el("td");
            priorityCell.appendChild(SH.priorityBadge(ticket.priority));
            row.appendChild(priorityCell);

            var statusCell = el("td");
            statusCell.appendChild(SH.statusBadge(ticket.status));
            row.appendChild(statusCell);

            var aiCell = el("td");
            if (ticket.aiSentiment) { aiCell.appendChild(SH.sentimentBadge(ticket.aiSentiment)); }
            if (ticket.aiEscalated) {
                aiCell.appendChild(document.createTextNode(" "));
                aiCell.appendChild(el("span", "badge badge-escalated", "Escalated"));
            }
            if (!ticket.aiSentiment && !ticket.aiEscalated) { aiCell.textContent = "-"; }
            row.appendChild(aiCell);

            var assignedCell = el("td");
            if (ticket.assignedToEmail) {
                assignedCell.textContent = ticket.assignedToName || ticket.assignedToEmail;
            } else {
                assignedCell.appendChild(el("span", "badge badge-unclaimed", "Unassigned"));
            }
            row.appendChild(assignedCell);

            row.appendChild(el("td", null, formatDate(ticket.createdAt)));

            row.addEventListener("click", function () { openDrawer(ticket); });
            body.appendChild(row);
        });
    }

    // ---------- actions ----------

    async function afterChange(updated, message) {
        current = updated;
        SH.showToast(message, "success");
        await loadAll(true);
        renderDrawer();
        loadConversation();
    }

    async function changeStatus(status) {
        if (status === current.status) {
            SH.showToast("The status is already " + pretty(status) + ".", "error");
            return;
        }
        try {
            var updated = await api("/tickets/" + current.id + "/status", { method: "PATCH", body: { status: status } });
            await afterChange(updated, "Status changed to " + pretty(status) + ".");
        } catch (error) {
            SH.showToast(error.message, "error");
        }
    }

    async function changePriority(priority) {
        if (priority === current.priority) {
            SH.showToast("The priority is already " + pretty(priority) + ".", "error");
            return;
        }
        try {
            var updated = await api("/tickets/" + current.id + "/priority", { method: "PATCH", body: { priority: priority } });
            await afterChange(updated, "Priority changed to " + pretty(priority) + ".");
        } catch (error) {
            SH.showToast(error.message, "error");
        }
    }

    async function assignAgent(agentId) {
        if (!agentId) {
            SH.showToast("Please choose an agent first.", "error");
            return;
        }
        if (current.assignedToId !== null && current.assignedToId !== undefined && String(current.assignedToId) === String(agentId)) {
            SH.showToast("The ticket is already assigned to this agent.", "error");
            return;
        }
        try {
            var updated = await api("/tickets/" + current.id + "/assign/" + agentId, { method: "PATCH" });
            await afterChange(updated, "Ticket assigned to " + (updated.assignedToName || updated.assignedToEmail) + ".");
        } catch (error) {
            SH.showToast(error.message, "error");
        }
    }

    async function deleteTicket() {
        var id = current.id;
        try {
            await api("/tickets/" + id, { method: "DELETE" });
            SH.showToast("Ticket #" + id + " was deleted.", "success");
            closeDrawer();
            await loadAll(true);
        } catch (error) {
            SH.showToast(error.message, "error");
        }
    }

    // ---------- drawer ----------

    function openDrawer(ticket) {
        if (!current || current.id !== ticket.id) { confirmingDelete = false; }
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
        confirmingDelete = false;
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

    function controlRow(label, control, buttonText, onClick) {
        var row = el("div", "control-row");
        row.appendChild(el("label", null, label));
        row.appendChild(control);
        var button = el("button", "small-button", buttonText);
        button.type = "button";
        button.addEventListener("click", function () { SH.busy(button, onClick); });
        row.appendChild(button);
        return row;
    }

    function renderDrawer() {
        var ticket = current;
        var body = $("drawerBody");
        body.textContent = "";

        $("drawerTitle").textContent = "Ticket #" + ticket.id;

        var heading = el("h3", null, ticket.title);
        heading.style.marginBottom = "10px";
        body.appendChild(heading);

        var badges = el("div", "badge-row");
        badges.appendChild(SH.priorityBadge(ticket.priority));
        badges.appendChild(SH.statusBadge(ticket.status));
        if (!ticket.assignedToEmail) { badges.appendChild(el("span", "badge badge-unclaimed", "Unassigned")); }
        if (ticket.aiEscalated) { badges.appendChild(el("span", "badge badge-escalated", "AI escalated")); }
        body.appendChild(badges);

        // Details
        var details = section("Details");
        var list = el("dl", "meta-grid");
        metaItem(list, "Customer", (ticket.createdByName || "-") + (ticket.createdByEmail ? " (" + ticket.createdByEmail + ")" : ""));
        metaItem(list, "Category", pretty(ticket.category));
        metaItem(list, "Created", formatDate(ticket.createdAt));
        metaItem(list, "Last updated", formatDate(ticket.updatedAt));
        metaItem(list, "Assigned to", ticket.assignedToName || ticket.assignedToEmail || "Unassigned");
        details.appendChild(list);
        body.appendChild(details);

        var descriptionSection = section("Description");
        descriptionSection.appendChild(el("div", "description-box", ticket.description));
        body.appendChild(descriptionSection);

        // AI analysis (read only)
        var ai = section("AI analysis");
        var hasAi = ticket.aiSentiment || ticket.aiSuggestedResponse
            || (ticket.aiConfidence !== null && ticket.aiConfidence !== undefined);

        if (!hasAi) {
            ai.appendChild(el("p", "muted", "AI analysis is not available for this ticket."));
        } else {
            var card = el("div", "ai-card");
            var line = el("div", "ai-line");
            if (ticket.aiSentiment) {
                line.appendChild(document.createTextNode("Sentiment:"));
                line.appendChild(SH.sentimentBadge(ticket.aiSentiment));
            }
            if (ticket.aiConfidence !== null && ticket.aiConfidence !== undefined) {
                line.appendChild(document.createTextNode("Confidence: " + Math.round(ticket.aiConfidence * 100) + "%"));
            }
            card.appendChild(line);
            if (ticket.aiSuggestedResponse) {
                card.appendChild(el("div", "ai-reply", ticket.aiSuggestedResponse));
            }
            ai.appendChild(card);
        }
        body.appendChild(ai);

        // Manage
        var manage = section("Manage ticket");

        var agentSelect = el("select");
        var placeholder = el("option", null, agents.length ? "Select an agent..." : "No agents available");
        placeholder.value = "";
        agentSelect.appendChild(placeholder);
        agents.forEach(function (agent) {
            var option = el("option", null, (agent.name || agent.email) + " (" + agent.email + ")");
            option.value = agent.id;
            if (ticket.assignedToId !== null && ticket.assignedToId !== undefined && String(ticket.assignedToId) === String(agent.id)) {
                option.selected = true;
            }
            agentSelect.appendChild(option);
        });
        manage.appendChild(controlRow("Agent", agentSelect, "Assign", function () { return assignAgent(agentSelect.value); }));

        var statusSelect = makeSelect(STATUSES, ticket.status);
        manage.appendChild(controlRow("Status", statusSelect, "Update", function () { return changeStatus(statusSelect.value); }));

        var prioritySelect = makeSelect(PRIORITIES, ticket.priority);
        manage.appendChild(controlRow("Priority", prioritySelect, "Update", function () { return changePriority(prioritySelect.value); }));
        body.appendChild(manage);

        // Conversation (read only)
        var conversation = section("Conversation");
        var commentsBox = el("div");
        commentsBox.id = "commentsBox";
        commentsBox.appendChild(el("p", "muted", "Loading conversation..."));
        conversation.appendChild(commentsBox);
        body.appendChild(conversation);

        // History
        var history = section("History");
        var historyBox = el("div");
        historyBox.id = "historyBox";
        historyBox.appendChild(el("p", "muted", "Loading history..."));
        history.appendChild(historyBox);
        body.appendChild(history);

        // Danger zone
        var danger = section("Danger zone");
        var zone = el("div", "danger-zone");

        if (!confirmingDelete) {
            zone.appendChild(el("p", null, "Deleting a ticket permanently removes its messages, history and attachments."));
            var deleteButton = el("button", "danger-button", "Delete ticket");
            deleteButton.type = "button";
            deleteButton.addEventListener("click", function () {
                confirmingDelete = true;
                renderDrawer();
                loadConversation();
            });
            zone.appendChild(deleteButton);
        } else {
            zone.appendChild(el("p", null, "Delete ticket #" + ticket.id + " permanently? This cannot be undone."));
            var row = el("div", "control-row");
            var yes = el("button", "danger-button", "Yes, delete");
            yes.type = "button";
            yes.addEventListener("click", function () { SH.busy(yes, deleteTicket); });
            var no = el("button", "small-button secondary", "Cancel");
            no.type = "button";
            no.addEventListener("click", function () {
                confirmingDelete = false;
                renderDrawer();
                loadConversation();
            });
            row.appendChild(yes);
            row.appendChild(no);
            zone.appendChild(row);
        }
        danger.appendChild(zone);
        body.appendChild(danger);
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
        if (!current) { return; }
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

    var adminName = (SH.email || "Admin").split("@")[0];
    $("adminName").textContent = adminName;
    $("adminEmail").textContent = SH.email;
    $("profileAvatar").textContent = adminName.charAt(0).toUpperCase();

    // filter dropdowns
    STATUSES.forEach(function (status) {
        var option = el("option", null, pretty(status));
        option.value = status;
        $("filterStatus").appendChild(option);
    });
    PRIORITIES.forEach(function (priority) {
        var option = el("option", null, pretty(priority));
        option.value = priority;
        $("filterPriority").appendChild(option);
    });

    ["filterStatus", "filterPriority", "filterUnassigned"].forEach(function (id) {
        $(id).addEventListener("change", renderTable);
    });
    $("filterSearch").addEventListener("input", renderTable);

    $("clearFilters").addEventListener("click", function () {
        $("filterStatus").value = "";
        $("filterPriority").value = "";
        $("filterSearch").value = "";
        $("filterUnassigned").checked = false;
        renderTable();
    });

    $("logoutButton").addEventListener("click", SH.logout);
    $("refreshButton").addEventListener("click", function () {
        loadAll(false).then(function () { SH.showToast("Dashboard refreshed.", "success"); });
    });

    $("drawerClose").addEventListener("click", closeDrawer);
    $("drawerOverlay").addEventListener("click", closeDrawer);
    document.addEventListener("keydown", function (event) {
        if (event.key === "Escape" && current) { closeDrawer(); }
    });

    loadAll(false);

    setInterval(function () {
        if (!document.hidden) { loadAll(true); }
    }, REFRESH_MS);

})();
