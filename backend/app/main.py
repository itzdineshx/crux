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
    publisher: Optional[str] = None
    license: Optional[str] = None
    topics: List[str]
    download_url: str
    distribution_status: Optional[str] = None


def load_authoritative_packs() -> List[KnowledgePackItem]:
    catalog_path = Path(__file__).resolve().parent.parent.parent / "catalog" / "packs.json"
    download_base = os.environ.get("CRUX_PACK_DOWNLOAD_BASE_URL", "").rstrip("/")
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
                        publisher=item.get("publisher"),
                        license=item.get("license"),
                        topics=item["topics"],
                        download_url=(f'{download_base}/{pid}-{item["version"]}.zip'
                                      if download_base else item["download_url"]),
                        distribution_status=item.get("distribution_status"),
                    )
                )
            return items
    return []


OFFICIAL_PACKS = load_authoritative_packs()
PUBLISHED_PACKS = [pack for pack in OFFICIAL_PACKS if pack.distribution_status != "review"]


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
    filtered = PUBLISHED_PACKS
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
    for pack in PUBLISHED_PACKS:
        if pack.pack_id == pack_id or pack.id == pack_id:
            return pack
    raise HTTPException(status_code=404, detail="Knowledge pack not found")


@app.post("/v1/downloads/{pack_version_id}/url", tags=["downloads"])
def get_download_url(pack_version_id: str):
    for pack in PUBLISHED_PACKS:
        if pack_version_id in {f"{pack.pack_id}-{pack.version}", f"{pack.pack_id}-{pack.version}.zip"}:
            return {"download_url": pack.download_url}
    raise HTTPException(status_code=404, detail="Knowledge pack version not found")
