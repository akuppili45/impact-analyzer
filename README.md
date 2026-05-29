# Impact Analyzer

Prototype impact analysis system for a payment platform. Upload a PR JSON file and get a full breakdown of which downstream services and functions break, why, and in what order to fix them.

## Prerequisites

- Python 3.10+
- An Anthropic API key

## Setup

**1. Install dependencies**

```bash
pip install -r requirements.txt
```

**2. Set your API key**

```bash
export ANTHROPIC_API_KEY=your_key_here
```

## Running

```bash
python server.py
```

Expected startup output:
```
Initializing RAG store...
Indexed N chunks from 3 repos
Graph built: 7 nodes, 5 edges
Server ready. Open index.html in browser.
Listening on http://localhost:8081
```

The second time you start the server, the RAG index is already persisted so you'll see `Loaded existing index` instead of `Indexed`.

## Using the UI

1. Open `index.html` directly in your browser (double-click or `open index.html` on Mac)
2. Drag and drop `sample_pr.json` onto the upload zone, or click to browse
3. Review the PR summary card that appears
4. Click **Analyze Impact**

The UI runs three steps in sequence:
- **Step 1** — traverses the dependency graph and lists all impacted functions with depth and break risk
- **Step 2** — searches historical READMEs and past PRs for relevant context
- **Step 3** — calls Claude to synthesize a structured report

## Demo scenario

Upload `sample_pr.json`. It represents a breaking change to `PaymentService.charge()` in payments-core that adds a required `currency` parameter. The expected result:

| Function | Repo | Depth | Risk |
|---|---|---|---|
| OrderProcessor.submit | checkout-service | 1 | BREAKING |
| BillingCron.run | subscription-service | 1 | BREAKING |
| BillingCron.retry | subscription-service | 2 | BREAKING |

## Project structure

```
/repos
  /payments-core          ← PaymentService, AuthService (Java)
  /checkout-service       ← OrderProcessor (Java, depends on payments-core)
  /subscription-service   ← BillingCron (Java, depends on both)
graph.py                  ← hardcoded call graph + BFS traversal
rag.py                    ← ChromaDB RAG store over READMEs and prs.json
server.py                 ← Flask API server (3 endpoints)
index.html                ← single-file vanilla JS UI
sample_pr.json            ← ready-to-upload demo PR
requirements.txt
```

## API endpoints

All endpoints accept and return JSON. CORS is enabled so `index.html` can call them directly from the browser.

| Method | Path | Purpose |
|---|---|---|
| POST | `/analyze_impact` | BFS graph traversal — returns dependents with depth and break risk |
| POST | `/search_history` | Semantic search over repo docs — returns top 5 matched passages |
| POST | `/synthesize_report` | Calls Claude and returns a 5-section impact report |
| GET | `/tools` | Lists MCP tool definitions |

## Troubleshooting

**Port already in use** — another process is on 8081. Kill it or change the port in `server.py` line 180.

**`ANTHROPIC_API_KEY` not set** — the `/synthesize_report` step will fail. Steps 1 and 2 work without it.

**ChromaDB errors on startup** — delete the `chroma_store/` folder and restart. It will be re-indexed from scratch.
