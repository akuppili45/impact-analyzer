import json
import os
import textwrap

import chromadb

REPOS_DIR = os.path.join(os.path.dirname(__file__), "repos")
CHROMA_PATH = os.path.join(os.path.dirname(__file__), "chroma_store")
COLLECTION_NAME = "repo_knowledge"
CHUNK_SIZE = 200  # approximate words per chunk


def _chunk_text(text: str, source: str, repo: str, doc_type: str) -> list[dict]:
    """Split text into ~200-word passages."""
    words = text.split()
    chunks = []
    for i, start in enumerate(range(0, len(words), CHUNK_SIZE)):
        passage = " ".join(words[start : start + CHUNK_SIZE])
        chunks.append({
            "text": passage,
            "id": f"{source}::chunk{i}",
            "metadata": {"source": source, "repo": repo, "type": doc_type},
        })
    return chunks


def _load_chunks() -> list[dict]:
    chunks = []
    if not os.path.isdir(REPOS_DIR):
        return chunks

    for repo_name in sorted(os.listdir(REPOS_DIR)):
        repo_path = os.path.join(REPOS_DIR, repo_name)
        if not os.path.isdir(repo_path):
            continue

        readme_path = os.path.join(repo_path, "README.md")
        if os.path.isfile(readme_path):
            with open(readme_path) as f:
                text = f.read()
            chunks.extend(_chunk_text(text, f"{repo_name}/README.md", repo_name, "readme"))

        prs_path = os.path.join(repo_path, "prs.json")
        if os.path.isfile(prs_path):
            with open(prs_path) as f:
                prs = json.load(f)
            for pr in prs:
                # Serialize each PR as a self-contained passage
                passage = (
                    f"PR {pr['id']} [{pr['repo']}]: {pr['title']}. "
                    f"Changed functions: {', '.join(pr.get('changed_functions', []))}. "
                    f"{pr.get('description', '')} "
                    f"Diff: " +
                    " | ".join(
                        f"{d['file']}: before={d['before']!r} after={d['after']!r}"
                        for d in pr.get("diff", [])
                    )
                )
                chunks.append({
                    "text": passage,
                    "id": f"{repo_name}/prs.json::{pr['id']}",
                    "metadata": {
                        "source": f"{repo_name}/prs.json",
                        "repo": repo_name,
                        "type": "pr",
                    },
                })
    return chunks


_client = chromadb.PersistentClient(path=CHROMA_PATH)
_collection = None


def init() -> None:
    """Initialize (or load) the Chroma collection. Called once at server startup."""
    global _collection
    _collection = _client.get_or_create_collection(COLLECTION_NAME)

    existing_count = _collection.count()
    if existing_count > 0:
        # Determine how many repos contributed by inspecting metadata
        metadatas = _collection.get(include=["metadatas"])["metadatas"]
        repos = {m["repo"] for m in metadatas}
        print(f"Loaded existing index: {existing_count} chunks from {len(repos)} repos")
        return

    chunks = _load_chunks()
    if not chunks:
        print("Warning: no repo documents found to index.")
        return

    _collection.add(
        documents=[c["text"] for c in chunks],
        ids=[c["id"] for c in chunks],
        metadatas=[c["metadata"] for c in chunks],
    )

    repos = {c["metadata"]["repo"] for c in chunks}
    print(f"Indexed {len(chunks)} chunks from {len(repos)} repos")


def search(query: str, n_results: int = 5) -> list[dict]:
    """Query the collection and return top N results."""
    if _collection is None:
        raise RuntimeError("RAG store not initialized — call init() first")

    results = _collection.query(
        query_texts=[query],
        n_results=min(n_results, _collection.count()),
        include=["documents", "metadatas", "distances"],
    )

    output = []
    docs = results["documents"][0]
    metas = results["metadatas"][0]
    distances = results["distances"][0]
    for doc, meta, dist in zip(docs, metas, distances):
        output.append({
            "text": doc,
            "source": meta["source"],
            "repo": meta["repo"],
            "type": meta["type"],
            "score": round(1 - dist, 4),  # convert distance to similarity
        })
    return output
