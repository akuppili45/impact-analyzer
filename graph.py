from collections import deque

import graph_agent

# Populated at startup by init()
NODES: dict = {}
CALLS: dict = {}
_DEPENDENTS: dict = {}


def init() -> None:
    """Build the dependency graph from Java source via the agent (or cache)."""
    global NODES, CALLS, _DEPENDENTS

    data = graph_agent.build_graph()
    NODES = data["nodes"]
    CALLS = data["calls"]

    _DEPENDENTS = {fn: [] for fn in NODES}
    for caller, callees in CALLS.items():
        for callee in callees:
            if callee in _DEPENDENTS:
                _DEPENDENTS[callee].append(caller)


def _is_breaking(fn: str, diff: list[dict]) -> bool:
    """Return True if the diff for this function shows a signature change."""
    for entry in diff:
        before = entry.get("before", "")
        after = entry.get("after", "")
        if before != after and "(" in before and "(" in after:
            return True
    return False


def bfs(changed_functions: list[str], diff: list[dict]) -> list[dict]:
    """
    BFS over the reverse call graph from each changed function.
    Returns all transitively impacted functions with depth and break_risk.
    """
    break_risk_for_changed = {
        fn: "BREAKING" if _is_breaking(fn, diff) else "LOW_RISK"
        for fn in changed_functions
    }

    visited: set[str] = set(changed_functions)
    queue: deque[tuple[str, int, str]] = deque()

    for fn in changed_functions:
        risk = break_risk_for_changed[fn]
        for dependent in _DEPENDENTS.get(fn, []):
            if dependent not in visited:
                visited.add(dependent)
                queue.append((dependent, 1, risk))

    results = []
    while queue:
        fn, depth, parent_risk = queue.popleft()
        node = NODES.get(fn, {"repo": "unknown", "description": ""})
        results.append({
            "function": fn,
            "repo": node["repo"],
            "description": node["description"],
            "depth": depth,
            "break_risk": parent_risk,
        })
        for dependent in _DEPENDENTS.get(fn, []):
            if dependent not in visited:
                visited.add(dependent)
                queue.append((dependent, depth + 1, parent_risk))

    results.sort(key=lambda r: (r["depth"], r["function"]))
    return results


def graph_stats() -> tuple[int, int]:
    """Return (node_count, edge_count) for startup logging."""
    edge_count = sum(len(v) for v in CALLS.values())
    return len(NODES), edge_count
