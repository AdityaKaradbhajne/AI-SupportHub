import pytest
from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def analyze(title, description):
    return client.post("/analyze", json={"title": title, "description": description})


# ---------------- health ----------------

def test_health_reports_up():
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json()["status"] == "UP"


# ---------------- response shape ----------------

def test_response_has_exactly_the_fields_the_java_client_expects():
    response = analyze("Payment failed", "My payment failed and money was deducted")

    assert response.status_code == 200
    # AiAnalysisResponse.java: category, priority, sentiment, reply, escalate, confidence
    assert set(response.json().keys()) == {
        "category", "priority", "sentiment", "reply", "escalate", "confidence",
    }


# ---------------- categories ----------------

@pytest.mark.parametrize("title, description, expected", [
    ("Payment failed", "My payment failed and money was deducted", "BILLING"),
    ("Refund", "I want a refund for the invoice", "BILLING"),
    ("Cannot login", "I forgot my password and the account is locked", "ACCOUNT"),
    ("App crash", "The app shows an error and it keeps crashing", "TECHNICAL"),
    ("Hello", "Just saying hi to the team", "GENERAL"),
])
def test_category_is_detected(title, description, expected):
    assert analyze(title, description).json()["category"] == expected


def test_categories_match_the_java_enum():
    valid = {"TECHNICAL", "BILLING", "ACCOUNT", "GENERAL"}  # TicketCategory.java

    for title, description in [
        ("a", "payment problem"), ("b", "password problem"),
        ("c", "error problem"), ("d", "nothing special"),
    ]:
        assert analyze(title, description).json()["category"] in valid


# ---------------- priority and escalation ----------------

@pytest.mark.parametrize("description", [
    "My account was hacked, unauthorized login",
    "I think there was fraud on my card",
    "There was a data leak of my details",
])
def test_security_problems_are_critical_and_escalated(description):
    body = analyze("Security", description).json()

    assert body["priority"] == "CRITICAL"
    assert body["escalate"] is True
    assert "human agent" in body["reply"]


def test_urgent_problems_are_high_priority_but_not_escalated():
    body = analyze("Urgent", "This is urgent, my payment failed").json()

    assert body["priority"] == "HIGH"
    assert body["escalate"] is False


def test_questions_are_low_priority():
    body = analyze("Question", "I have a question about my invoice").json()

    assert body["priority"] == "LOW"


def test_ordinary_tickets_are_medium_priority():
    body = analyze("Slow", "The dashboard feels a bit slow").json()

    assert body["priority"] == "MEDIUM"


def test_priorities_match_the_java_enum():
    valid = {"LOW", "MEDIUM", "HIGH", "CRITICAL"}  # TicketPriority.java

    for description in ["hacked", "urgent", "question", "slow page"]:
        assert analyze("t", description).json()["priority"] in valid


# ---------------- sentiment ----------------

def test_angry_customers_are_negative():
    body = analyze("Terrible", "This is the worst service, I am very frustrated").json()

    assert body["sentiment"] == "NEGATIVE"


def test_happy_customers_are_positive():
    body = analyze("Thanks", "Thank you, the team was great").json()

    assert body["sentiment"] == "POSITIVE"


def test_plain_text_is_neutral():
    body = analyze("Info", "Please update my phone number").json()

    assert body["sentiment"] == "NEUTRAL"


# ---------------- confidence ----------------

def test_confidence_is_higher_when_keywords_match():
    matched = analyze("Billing", "payment refund invoice problem").json()["confidence"]
    unmatched = analyze("Hello", "nothing relevant at all").json()["confidence"]

    assert 0 <= unmatched < matched <= 1


# ---------------- validation ----------------

def test_empty_title_is_rejected():
    assert analyze("", "some description").status_code == 422


def test_missing_description_is_rejected():
    response = client.post("/analyze", json={"title": "only a title"})

    assert response.status_code == 422


def test_too_long_description_is_rejected():
    assert analyze("title", "x" * 5001).status_code == 422
