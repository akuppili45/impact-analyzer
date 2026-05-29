from collections import deque

# Each node: function_name -> {repo, description}
NODES = {
    "PaymentService.charge": {
        "repo": "payments-core",
        "description": "Charges a customer. Core payment primitive used by all billing flows.",
    },
    "PaymentService.refund": {
        "repo": "payments-core",
        "description": "Initiates a refund for a completed transaction.",
    },
    "AuthService.validate": {
        "repo": "payments-core",
        "description": "Validates a bearer token and returns the user principal.",
    },
    "OrderProcessor.submit": {
        "repo": "checkout-service",
        "description": "Validates cart, reserves inventory, and charges the customer via payments-core.",
    },
    "OrderProcessor.cancel": {
        "repo": "checkout-service",
        "description": "Cancels an order and initiates a refund via payments-core.",
    },
    "BillingCron.run": {
        "repo": "subscription-service",
        "description": "Main billing job: charges all subscribers due for renewal.",
    },
    "BillingCron.retry": {
        "repo": "subscription-service",
        "description": "Retry job: resubmits failed charges through checkout-service.",
    },
}

# Forward edges: caller -> [callees]  (what each function directly calls)
CALLS = {
    "OrderProcessor.submit":  ["PaymentService.charge"],
    "OrderProcessor.cancel":  ["PaymentService.refund"],
    "BillingCron.run":        ["PaymentService.charge"],
    "BillingCron.retry":      ["OrderProcessor.submit"],
}

# Reverse edges: callee -> [callers]  (who depends on each function)
# Built once at module load from CALLS.
_DEPENDENTS: dict[str, list[str]] = {fn: [] for fn in NODES}
for caller, callees in CALLS.items():
    for callee in callees:
        _DEPENDENTS[callee].append(caller)


def _is_breaking(fn: str, diff: list[dict]) -> bool:
    """Return True if the diff for this function shows a signature change."""
    for entry in diff:
        before = entry.get("before", "")
        after = entry.get("after", "")
        # Signature change: the before/after differ and both look like declarations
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

    # Seed queue with direct dependents of each changed function
    for fn in changed_functions:
        risk = break_risk_for_changed[fn]
        for dependent in _DEPENDENTS.get(fn, []):
            if dependent not in visited:
                visited.add(dependent)
                queue.append((dependent, 1, risk))

    results = []
    while queue:
        fn, depth, parent_risk = queue.popleft()
        node = NODES[fn]
        # A dependent inherits BREAKING risk if any ancestor in its path is breaking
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
