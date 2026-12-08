// Customer ticket page: progress, details and the conversation with support.
(function () {
    "use strict";

    if (!SH.requireRole("CUSTOMER")) { return; }

    var $ = SH.$, el = SH.el, pretty = SH.pretty, formatDate = SH.formatDate, api = SH.api;

    var STEPS = ["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"];
    var STEP_LABELS = { OPEN: "Received", IN_PROGRESS: "In progress", RESOLVED: "Resolved", CLOSED: "Closed" };

    var ticket = null;

    $("logoutButton").addEventListener("click", SH.logout);

    function showError(message) {
        var box = $("pageError");
        box.textContent = message;
        box.classList.remove("hidden");
        $("ticketView").classList.add("hidden");
    }

    // The ticket id comes from the address: customer-ticket.html?id=12
    var rawId = new URLSearchParams(window.location.search).get("id");
    if (!rawId || !/^[0-9]+$/.test(rawId)) {
        showError("This ticket link is not valid. Please open the ticket from your ticket list.");
        return;
    }
    var ticketId = Number(rawId);

    function renderStepper() {
        var box = $("stepper");
        box.textContent = "";
        var currentIndex = STEPS.indexOf(ticket.status);

        STEPS.forEach(function (step, index) {
            var className = "step";
            if (index < currentIndex) { className += " done"; }
            if (index === currentIndex) { className += " current"; }
            box.appendChild(el("div", className, STEP_LABELS[step]));
        });

        $("agentLine").textContent = ticket.assignedToName || ticket.assignedToEmail
            ? "Your ticket is being handled by " + (ticket.assignedToName || ticket.assignedToEmail) + "."
            : "Your ticket is waiting for a support agent to pick it up.";
    }

    function renderTicket() {
        $("ticketTitle").textContent = ticket.title;
        $("ticketSubtitle").textContent = "Ticket #" + ticket.id + " · created " + formatDate(ticket.createdAt);

        renderStepper();

        var grid = $("detailsGrid");
        grid.textContent = "";
        [
            ["Status", null],
            ["Priority", null],
            ["Category", pretty(ticket.category)],
            ["Last updated", formatDate(ticket.updatedAt)]
        ].forEach(function (pair) {
            var box = el("div");
            box.appendChild(el("dt", null, pair[0]));
            var dd = el("dd");
            if (pair[0] === "Status") { dd.appendChild(SH.statusBadge(ticket.status)); }
            else if (pair[0] === "Priority") { dd.appendChild(SH.priorityBadge(ticket.priority)); }
            else { dd.textContent = pair[1]; }
            box.appendChild(dd);
            grid.appendChild(box);
        });

        $("description").textContent = ticket.description;

        var closed = ticket.status === "CLOSED";
        $("replyArea").classList.toggle("hidden", closed);
        $("closedNote").classList.toggle("hidden", !closed);

        $("pageError").classList.add("hidden");
        $("ticketView").classList.remove("hidden");
    }

    function renderComment(comment, isReply) {
        var isMe = ticket && comment.authorName && comment.authorName === ticket.createdByName;
        var item = el("div", isReply ? "comment reply" : "comment");
        item.appendChild(el("div", "comment-meta", (isMe ? "You" : (comment.authorName || "Support") + " (Support)") + " · " + formatDate(comment.createdAt)));
        item.appendChild(el("div", "comment-text", comment.content));
        return item;
    }

    async function loadComments() {
        var box = $("commentsBox");
        try {
            var comments = await api("/tickets/" + ticketId + "/comments");
            box.textContent = "";
            if (!Array.isArray(comments) || comments.length === 0) {
                box.appendChild(el("p", "muted", "No messages yet. Our team will reply here."));
                return;
            }
            comments.forEach(function (comment) {
                box.appendChild(renderComment(comment, false));
                (comment.replies || []).forEach(function (reply) {
                    box.appendChild(renderComment(reply, true));
                });
            });
        } catch (error) {
            box.textContent = "Unable to load the conversation: " + error.message;
        }
    }

    async function sendMessage() {
        var text = $("replyBox").value.trim();
        if (!text) {
            SH.showToast("Please write a message first.", "error");
            return;
        }
        try {
            await api("/tickets/" + ticketId + "/comments", { method: "POST", body: { content: text } });
            $("replyBox").value = "";
            SH.showToast("Message sent.", "success");
            await loadComments();
        } catch (error) {
            SH.showToast(error.message, "error");
        }
    }

    async function loadTicket() {
        try {
            ticket = await api("/tickets/" + ticketId);
            renderTicket();
            await loadComments();
        } catch (error) {
            showError("Unable to open this ticket: " + error.message);
        }
    }

    $("sendButton").addEventListener("click", function () {
        SH.busy($("sendButton"), sendMessage);
    });

    loadTicket();

    // Pick up new replies from support while the page is open
    setInterval(async function () {
        if (document.hidden || !ticket) { return; }
        try {
            ticket = await api("/tickets/" + ticketId);
            renderTicket();
            await loadComments();
        } catch (error) {
            // ignore temporary errors
        }
    }, 30000);

})();
