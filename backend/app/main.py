import json
import os
from pathlib import Path
from typing import List, Optional
from fastapi import FastAPI, HTTPException, Query
from pydantic import BaseModel, Field

app = FastAPI(
    title="CRUX Catalog API",
    version="1.1.0",
    description="Official CRUX Knowledge Pack Catalog service. Optional for local inference.",
)


class KnowledgePackItem(BaseModel):
    id: str
    pack_id: str
    title: str
    description: str
    category: str
    version: str
    size: str
    icon_color_hex: int
    checksum_sha256: str
    provenance: str
    publisher: str = "CRUX Knowledge Foundation"
    license: str = "CC-BY-4.0"
    topics: List[str]
    download_url: str


def load_authoritative_packs() -> List[KnowledgePackItem]:
    catalog_path = Path(__file__).resolve().parent.parent.parent / "catalog" / "packs.json"
    if catalog_path.exists():
        with open(catalog_path, "r", encoding="utf-8") as f:
            raw_catalog = json.load(f)
            items = []
            for item in raw_catalog:
                pid = item.get("id") or item.get("pack_id")
                items.append(
                    KnowledgePackItem(
                        id=pid,
                        pack_id=pid,
                        title=item["title"],
                        description=item["description"],
                        category=item["category"],
                        version=item["version"],
                        size=item["size"],
                        icon_color_hex=item["icon_color_hex"],
                        checksum_sha256=item["checksum_sha256"],
                        provenance=item.get("provenance", "CRUX Curated Corpus"),
                        publisher=item.get("publisher", "CRUX Knowledge Foundation"),
                        license=item.get("license", "CC-BY-4.0"),
                        topics=item["topics"],
                        download_url=item["download_url"],
                    )
                )
            return items
    return []


OFFICIAL_PACKS = load_authoritative_packs()


@app.get("/health", tags=["health"])
def health():
    return {"status": "ok", "service": "crux-catalog", "version": "1.1.0"}


@app.get("/api/v1/packs", tags=["packs"])
def list_packs(
    category: Optional[str] = None,
    query: Optional[str] = None,
    cursor: int = Query(default=0, ge=0),
    limit: int = Query(default=10, ge=1, le=50),
):
    filtered = OFFICIAL_PACKS
    if category:
        filtered = [p for p in filtered if p.category.lower() == category.lower()]
    if query:
        q = query.lower()
        filtered = [
            p
            for p in filtered
            if q in p.title.lower()
            or q in p.description.lower()
            or any(q in t.lower() for t in p.topics)
        ]

    total = len(filtered)
    items = filtered[cursor : cursor + limit]
    next_cursor = cursor + limit if cursor + limit < total else None

    return {
        "items": items,
        "total": total,
        "cursor": cursor,
        "next_cursor": next_cursor,
    }


@app.get("/api/v1/packs/{pack_id}", tags=["packs"])
def get_pack(pack_id: str):
    for pack in OFFICIAL_PACKS:
        if pack.pack_id == pack_id or pack.id == pack_id:
            return pack
    raise HTTPException(status_code=404, detail="Knowledge pack not found")


@app.post("/v1/downloads/{pack_version_id}/url", tags=["downloads"])
def get_download_url(pack_version_id: str):
    # Strip any directory traversal attempt
    safe_name = os.path.basename(pack_version_id).replace("..", "")
    if not safe_name.endswith(".zip"):
        safe_name = f"{safe_name}.zip"

    return {
        "download_url": f"https://github.com/itzdineshx/crux/releases/download/v1.0.0/{safe_name}",
        "expires_in_seconds": 3600,
    }
