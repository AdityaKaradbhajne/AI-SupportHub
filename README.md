# AI SupportHub

AI-powered customer support and ticket automation platform.

**Stack:** Java / Spring Boot 4, Spring Security + JWT, PostgreSQL, FastAPI (Python), HTML/CSS/JavaScript.

## Features

- JWT authentication with three roles: CUSTOMER, AGENT, ADMIN
- Ticket lifecycle: create, assign, status and priority updates, delete
- Comments, replies, ticket history and file attachments (5 MB limit)
- AI analysis on every new ticket: category, priority, sentiment, suggested reply, escalation flag
- Critical tickets are raised to CRITICAL priority automatically and recorded in the ticket history
- If the AI service is down, tickets are still saved without AI data

## Architecture

```
Browser -> Spring Boot REST API -> PostgreSQL
                    |
                    +--> FastAPI AI service (POST /analyze)
```

The AI service is currently rule-based (keyword analysis). It can be replaced by an LLM without changing the Java code.

## Run locally

1. Create a PostgreSQL database named `supporthub`.
2. Set environment variables `DB_PASSWORD` and `JWT_SECRET` (32+ characters).
3. Copy `src/main/resources/application.properties.example` to `application.properties`.
4. Start the AI service:
   ```
   cd ai-service
   pip install -r requirements.txt
   python -m uvicorn app.main:app --reload --port 8001
   ```
5. Run `SupportHubApplication` (Eclipse) or `./mvnw spring-boot:run`.
6. Swagger UI: http://localhost:8080/swagger-ui.html
7. Open `frontend/index.html` with a static server on port 5500 (for example VS Code Live Server).

New users register as CUSTOMER. Promote a user to AGENT or ADMIN in the `users` table.

## API overview

| Area | Endpoints |
|---|---|
| Auth | POST /api/auth/register, POST /api/auth/login |
| Tickets | POST /api/tickets, GET /api/tickets/my, GET /api/tickets/{id}, PATCH /api/tickets/{id}/status, PATCH /api/tickets/{id}/priority |
| Agent / Admin | GET /api/tickets, GET /api/tickets/assigned, GET /api/tickets/unassigned, PATCH /api/tickets/{id}/assign/{agentId}, DELETE /api/tickets/{id} |
| Comments | /api/tickets/{id}/comments |
| History | GET /api/tickets/{id}/history |
| Attachments | /api/tickets/{id}/attachments |

## Roadmap

- [x] Authentication, roles, tickets, comments, history, attachments
- [x] AI analysis service (rule-based)
- [x] Agent and admin dashboards
- [ ] LLM integration
- [ ] Docker Compose and CI
- [ ] Automated tests
