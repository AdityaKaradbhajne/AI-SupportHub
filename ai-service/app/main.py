import re
from fastapi import FastAPI
from pydantic import BaseModel, Field

app = FastAPI(title="SupportHub AI Service", version="1.0.0")


class TicketInput(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    description: str = Field(min_length=1, max_length=5000)


class Analysis(BaseModel):
    category: str
    priority: str
    sentiment: str
    reply: str
    escalate: bool
    confidence: float


CATEGORY_KEYWORDS = {
    "BILLING": ["payment", "paid", "refund", "charge", "charged", "invoice",
                "billing", "transaction", "deducted", "money"],
    "ACCOUNT": ["login", "log in", "password", "account", "sign in", "otp",
                "locked", "username", "verification"],
    "TECHNICAL": ["error", "bug", "crash", "crashed", "not working", "slow",
                  "down", "loading", "exception", "freeze", "broken"],
}
CRITICAL_WORDS = ["fraud", "hacked", "stolen", "unauthorized", "data leak",
                  "security breach", "compromised"]
HIGH_WORDS = ["urgent", "asap", "blocked", "failed", "deducted",
              "charged twice", "cannot access", "can't access", "not received"]
LOW_WORDS = ["suggestion", "feedback", "how to", "question", "wondering"]
NEGATIVE_WORDS = ["angry", "terrible", "worst", "frustrated", "unacceptable",
                  "disappointed", "bad", "waste"]
POSITIVE_WORDS = ["thanks", "thank you", "great", "love", "appreciate", "excellent"]

REPLIES = {
    "BILLING": "Thank you for contacting us about your payment. We are reviewing "
               "the transaction details and will update you shortly.",
    "ACCOUNT": "Thank you for reaching out. We are looking into your account "
               "access issue and will help you regain access as soon as possible.",
    "TECHNICAL": "Thank you for reporting this problem. Our technical team is "
                 "investigating and will share an update soon.",
    "GENERAL": "Thank you for contacting support. Our team has received your "
               "request and will respond shortly.",
}


def count(text: str, words: list[str]) -> int:
    return sum(1 for w in words if re.search(r"\b" + re.escape(w) + r"\b", text))


def analyze_text(t: TicketInput) -> Analysis:
    text = f"{t.title} {t.description}".lower()

    scores = {c: count(text, w) for c, w in CATEGORY_KEYWORDS.items()}
    best = max(scores, key=scores.get)
    hits = scores[best]
    category = best if hits > 0 else "GENERAL"
    confidence = min(0.95, 0.5 + 0.15 * hits) if hits > 0 else 0.4

    if count(text, CRITICAL_WORDS):
        priority = "CRITICAL"
    elif count(text, HIGH_WORDS):
        priority = "HIGH"
    elif count(text, LOW_WORDS):
        priority = "LOW"
    else:
        priority = "MEDIUM"

    neg, pos = count(text, NEGATIVE_WORDS), count(text, POSITIVE_WORDS)
    sentiment = "NEGATIVE" if neg > pos else "POSITIVE" if pos > neg else "NEUTRAL"

    escalate = priority == "CRITICAL"
    reply = REPLIES[category]
    if escalate:
        reply += (" Because this may involve your security, it has been flagged "
                  "for urgent review by a human agent.")

    return Analysis(category=category, priority=priority, sentiment=sentiment,
                    reply=reply, escalate=escalate, confidence=round(confidence, 2))


@app.get("/health")
def health():
    return {"status": "UP", "mode": "mock"}


@app.post("/analyze", response_model=Analysis)
def analyze(t: TicketInput):
    return analyze_text(t)
