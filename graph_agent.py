import json
import os
import time

import anthropic

REPOS_DIR = os.path.join(os.path.dirname(__file__), "repos")
CACHE_PATH = os.path.join(os.path.dirname(__file__), "graph_cache.json")

_client = anthropic.Anthropic()

_READ_FILE_TOOL = {
    "name": "read_file",
    "description": "Read the contents of a Java source file.",
    "input_schema": {
        "type": "object",
        "properties": {
            "path": {"type": "string", "description": "Absolute path to the file"}
        },
        "required": ["path"],
    },
}


def _collect_java_files() -> list[dict]:
    """Return [{path, repo}] for every .java file under /repos."""
    files = []
    for repo_name in sorted(os.listdir(REPOS_DIR)):
        repo_path = os.path.join(REPOS_DIR, repo_name)
        if not os.path.isdir(repo_path):
            continue
        for root, _, filenames in os.walk(repo_path):
            for fname in filenames:
                if fname.endswith(".java"):
                    files.append({"path": os.path.join(root, fname), "repo": repo_name})
    return files


def _cache_is_fresh(java_files: list[dict]) -> bool:
    if not os.path.exists(CACHE_PATH):
        return False
    cache_mtime = os.path.getmtime(CACHE_PATH)
    return all(os.path.getmtime(f["path"]) <= cache_mtime for f in java_files)


def _run_agent(java_files: list[dict]) -> dict:
    """Run a Claude tool-use agent that reads Java files and returns a graph."""
    file_list = "\n".join(
        f"  [{f['repo']}] {f['path']}" for f in java_files
    )

    prompt = f"""You are a code analysis agent. Your job is to analyze Java source files and extract a cross-service dependency graph.

The project has these Java source files:
{file_list}

Use the read_file tool to read each file. Then produce a JSON object with exactly this schema:

{{
  "nodes": {{
    "ClassName.methodName": {{
      "repo": "<repo-folder-name>",
      "description": "<one sentence describing what this method does>"
    }}
  }},
  "calls": {{
    "ClassName.methodName": ["OtherClass.methodName"]
  }}
}}

Rules:
- Include only PUBLIC methods from the main actor classes (PaymentService, AuthService, OrderProcessor, BillingCron). Exclude model classes, exceptions, repositories, audit logs, and test files.
- For "calls": only include cross-service calls — where one class calls a method on an injected dependency from a DIFFERENT repo. Look at constructor parameters to identify injected dependencies, then find where those fields are used in method bodies.
- Do not include calls to InventoryClient, StripeGateway, SubscriptionRepository, or BillingAuditLog — those are infrastructure, not cross-service.
- Read all files before responding. When done, output ONLY the raw JSON with no markdown fences."""

    messages = [{"role": "user", "content": prompt}]

    while True:
        response = _client.messages.create(
            model="claude-sonnet-4-6",
            max_tokens=4000,
            tools=[_READ_FILE_TOOL],
            messages=messages,
        )

        # Collect any tool calls and respond to them
        tool_uses = [b for b in response.content if b.type == "tool_use"]
        if not tool_uses:
            # No more tool calls — extract the final text response
            text_blocks = [b for b in response.content if b.type == "text"]
            if not text_blocks:
                raise RuntimeError("Agent produced no text output")
            return json.loads(text_blocks[0].text)

        # Execute all tool calls and feed results back
        messages.append({"role": "assistant", "content": response.content})
        tool_results = []
        for tool_use in tool_uses:
            path = tool_use.input.get("path", "")
            try:
                with open(path) as f:
                    content = f.read()
            except FileNotFoundError:
                content = f"ERROR: file not found: {path}"
            tool_results.append({
                "type": "tool_result",
                "tool_use_id": tool_use.id,
                "content": content,
            })
        messages.append({"role": "user", "content": tool_results})


def build_graph() -> dict:
    """
    Return {nodes, calls} either from cache or by running the agent.
    Caller decides whether to use cache based on _cache_is_fresh().
    """
    java_files = _collect_java_files()

    if _cache_is_fresh(java_files):
        with open(CACHE_PATH) as f:
            data = json.load(f)
        print(f"Graph loaded from cache: {len(data['nodes'])} nodes, "
              f"{sum(len(v) for v in data['calls'].values())} edges")
        return data

    print("Running code analysis agent...")
    data = _run_agent(java_files)

    with open(CACHE_PATH, "w") as f:
        json.dump(data, f, indent=2)

    print(f"Graph built by agent: {len(data['nodes'])} nodes, "
          f"{sum(len(v) for v in data['calls'].values())} edges")
    return data
