import json
import os

import anthropic
from flask import Flask, jsonify, request
from flask_cors import CORS

import graph
import rag

app = Flask(__name__)
CORS(app)

_anthropic = anthropic.Anthropic()  # reads ANTHROPIC_API_KEY from env


# ---------------------------------------------------------------------------
# MCP tool definitions (returned as metadata alongside each endpoint response)
# ---------------------------------------------------------------------------

MCP_TOOLS = [
    {
        "name": "analyze_impact",
        "description": "BFS traversal of the call graph to find all downstream dependents of changed functions.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "changed_functions": {"type": "array", "items": {"type": "string"}},
                "diff": {"type": "array", "items": {"type": "object"}},
            },
            "required": ["changed_functions"],
        },
    },
    {
        "name": "search_history",
        "description": "Semantic search over historical READMEs and PRs using ChromaDB RAG.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "changed_functions": {"type": "array", "items": {"type": "string"}},
                "description": {"type": "string"},
            },
            "required": ["changed_functions"],
        },
    },
    {
        "name": "synthesize_report",
        "description": "Calls Claude to produce a structured impact report from graph and RAG results.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "graph_results": {"type": "array"},
                "history_results": {"type": "array"},
                "diff": {"type": "array"},
                "pr_title": {"type": "string"},
            },
            "required": ["graph_results", "history_results", "diff", "pr_title"],
        },
    },
]


# ---------------------------------------------------------------------------
# Endpoints
# ---------------------------------------------------------------------------


@app.post("/analyze_impact")
def analyze_impact():
    body = request.get_json(force=True)
    changed_functions = body.get("changed_functions", [])
    diff = body.get("diff", [])

    if not changed_functions:
        return jsonify({"error": "changed_functions is required"}), 400

    dependents = graph.bfs(changed_functions, diff)
    return jsonify({"dependents": dependents, "_tool": "analyze_impact"})


@app.post("/search_history")
def search_history():
    body = request.get_json(force=True)
    changed_functions = body.get("changed_functions", [])
    description = body.get("description", "")

    query = " ".join(changed_functions) + (" " + description if description else "")
    results = rag.search(query.strip(), n_results=5)
    return jsonify({"results": results, "_tool": "search_history"})


@app.post("/synthesize_report")
def synthesize_report():
    body = request.get_json(force=True)
    graph_results = body.get("graph_results", [])
    history_results = body.get("history_results", [])
    diff = body.get("diff", [])
    pr_title = body.get("pr_title", "Unknown PR")

    # Format graph results for the prompt
    graph_text = "\n".join(
        f"  - {r['function']} ({r['repo']}) — depth {r['depth']}, risk: {r['break_risk']}"
        for r in graph_results
    ) or "  (no downstream dependents found)"

    # Format RAG chunks for the prompt
    history_text = "\n\n".join(
        f"[{r['type'].upper()} from {r['repo']} — {r['source']}]\n{r['text']}"
        for r in history_results
    ) or "(no historical context found)"

    # Format diff
    diff_text = "\n".join(
        f"  {d.get('file','?')}: before={d.get('before','?')!r}  →  after={d.get('after','?')!r}"
        for d in diff
    ) or "  (no diff provided)"

    prompt = f"""You are a senior software architect reviewing an impact analysis report for a code change.

PR TITLE: {pr_title}

EXACT DIFF:
{diff_text}

DEPENDENCY GRAPH TRAVERSAL RESULTS:
{graph_text}

HISTORICAL CONTEXT (from RAG search over past PRs and service READMEs):
{history_text}

Write a concise impact analysis report with exactly these five sections:

SUMMARY
One paragraph: what changed, whether it is breaking, and the overall blast radius.

DIRECT IMPACT (depth 1)
Bullet list of functions directly calling the changed function(s). For each: state what breaks and why.

TRANSITIVE IMPACT (depth 2+)
Bullet list of functions impacted indirectly. For each: state the chain of calls that exposes them.

HISTORICAL CONTEXT
What do past PRs and README notes tell us about how similar changes were handled? Any patterns or warnings?

RECOMMENDED FIX ORDER
Ordered list of which service to update first, second, third — with a one-sentence reason for each ordering decision.

Be specific and technical. Do not repeat the raw data verbatim; synthesize it into actionable engineering guidance."""

    message = _anthropic.messages.create(
        model="claude-sonnet-4-6",
        max_tokens=1000,
        messages=[{"role": "user", "content": prompt}],
    )

    report = message.content[0].text
    return jsonify({"report": report, "_tool": "synthesize_report"})


@app.get("/tools")
def list_tools():
    """Returns MCP tool definitions for discovery."""
    return jsonify({"tools": MCP_TOOLS})


# ---------------------------------------------------------------------------
# Startup
# ---------------------------------------------------------------------------

if __name__ == "__main__":
    print("Initializing RAG store...")
    rag.init()

    print("Initializing dependency graph...")
    graph.init()
    nodes, edges = graph.graph_stats()
    print(f"Graph ready: {nodes} nodes, {edges} edges")

    print("Server ready. Open index.html in browser.")
    print("Listening on http://localhost:8081\n")

    app.run(host="0.0.0.0", port=8081, debug=False)
