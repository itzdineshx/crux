import os
import json
import hashlib
from pathlib import Path
from fastapi.testclient import TestClient
from app.main import app, OFFICIAL_PACKS

client = TestClient(app)

BASE_DIR = Path(__file__).resolve().parent.parent.parent
CATALOG_FILE = BASE_DIR / "catalog" / "packs.json"
PACKS_DIR = BASE_DIR / "catalog" / "packs"


def test_health_endpoint():
    response = client.get("/health")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "ok"
    assert data["service"] == "crux-catalog"
    assert data["version"] == "1.1.0"


def test_openapi_schema_generation():
    response = client.get("/openapi.json")
    assert response.status_code == 200
    schema = response.json()
    assert schema["info"]["title"] == "CRUX Catalog API"
    assert schema["info"]["version"] == "1.1.0"


def test_packs_matches_catalog_json_and_real_zips():
    assert CATALOG_FILE.exists(), f"Missing catalog file: {CATALOG_FILE}"
    with open(CATALOG_FILE, "r", encoding="utf-8") as f:
        catalog_packs = json.load(f)

    assert len(OFFICIAL_PACKS) == 9
    assert len(catalog_packs) == 9

    catalog_map = {p["id"]: p for p in catalog_packs}

    for pack in OFFICIAL_PACKS:
        pid = pack.pack_id
        assert pid in catalog_map, f"Pack {pid} not found in catalog/packs.json"
        cat_p = catalog_map[pid]

        assert pack.version == cat_p["version"]
        assert pack.title == cat_p["title"]
        assert pack.checksum_sha256 == cat_p["checksum_sha256"]
        assert pack.size == cat_p["size"]

        # Verify real zip file on disk
        zip_filename = f"{pid}-{pack.version}.zip"
        zip_path = PACKS_DIR / zip_filename
        assert zip_path.exists(), f"ZIP missing on disk: {zip_path}"

        real_hash = hashlib.sha256(zip_path.read_bytes()).hexdigest()
        assert real_hash == pack.checksum_sha256, f"Hash mismatch for {pid}: {real_hash} != {pack.checksum_sha256}"


def test_list_packs_no_filter():
    response = client.get("/api/v1/packs")
    assert response.status_code == 200
    data = response.json()
    assert data["total"] == 7
    assert len(data["items"]) == 7
    assert data["cursor"] == 0
    assert data["next_cursor"] is None


def test_list_packs_category_filter():
    # Case-insensitive match
    response = client.get("/api/v1/packs?category=medical%20%26%20safety")
    assert response.status_code == 200
    data = response.json()
    assert data["total"] == 0

    # Unknown category returns 0 items
    response_unknown = client.get("/api/v1/packs?category=non_existent_category")
    assert response_unknown.status_code == 200
    data_unknown = response_unknown.json()
    assert data_unknown["total"] == 0
    assert len(data_unknown["items"]) == 0


def test_list_packs_query_filter():
    # Search title
    resp_title = client.get("/api/v1/packs?query=electronics")
    assert resp_title.status_code == 200
    assert any(p["pack_id"] == "field_electronics" for p in resp_title.json()["items"])

    # Search description
    resp_desc = client.get("/api/v1/packs?query=multimeter")
    assert resp_desc.status_code == 200
    assert any(p["pack_id"] == "field_electronics" for p in resp_desc.json()["items"])

    # Search topics
    resp_topic = client.get("/api/v1/packs?query=tourniquets")
    assert resp_topic.status_code == 200
    assert resp_topic.json()["total"] == 0

    # Empty query returns all
    resp_empty = client.get("/api/v1/packs?query=")
    assert resp_empty.status_code == 200
    assert resp_empty.json()["total"] == 7

    # Special characters sanitize without crashing
    resp_special = client.get("/api/v1/packs?query=%22%20*%20-%20(%20)%20AND%20OR")
    assert resp_special.status_code == 200
    assert resp_special.json()["total"] == 0


def test_list_packs_pagination_boundaries():
    # Valid limit=5
    resp = client.get("/api/v1/packs?cursor=0&limit=5")
    assert resp.status_code == 200
    data = resp.json()
    assert len(data["items"]) == 5
    assert data["total"] == 7
    assert data["cursor"] == 0
    assert data["next_cursor"] == 5

    # Second page reaches end with next_cursor = None
    resp_page2 = client.get("/api/v1/packs?cursor=5&limit=5")
    assert resp_page2.status_code == 200
    data2 = resp_page2.json()
    assert len(data2["items"]) == 2
    assert data2["next_cursor"] is None

    # Invalid cursor < 0
    resp_neg_cursor = client.get("/api/v1/packs?cursor=-1")
    assert resp_neg_cursor.status_code == 422

    # Invalid limit < 1
    resp_zero_limit = client.get("/api/v1/packs?limit=0")
    assert resp_zero_limit.status_code == 422

    # Invalid limit > 50
    resp_over_limit = client.get("/api/v1/packs?limit=51")
    assert resp_over_limit.status_code == 422

    # Valid boundary limit 50
    resp_max_limit = client.get("/api/v1/packs?limit=50")
    assert resp_max_limit.status_code == 200

    # Non-numeric limit
    resp_str_limit = client.get("/api/v1/packs?limit=abc")
    assert resp_str_limit.status_code == 422


def test_get_pack_by_id():
    known_ids = [
        "field_electronics",
        "dev_cheatsheets", "comp_tech", "devices_repairs",
        "learning", "programming", "languages"
    ]
    for pid in known_ids:
        resp = client.get(f"/api/v1/packs/{pid}")
        assert resp.status_code == 200, f"Failed to get pack {pid}"
        data = resp.json()
        assert data["pack_id"] == pid
        assert data["id"] == pid

    assert client.get("/api/v1/packs/first_aid").status_code == 404
    assert client.get("/api/v1/packs/wilderness_survival").status_code == 404

    # 404 for unknown
    resp_404 = client.get("/api/v1/packs/non_existent_pack_id")
    assert resp_404.status_code == 404
    assert resp_404.json()["detail"] == "Knowledge pack not found"

    # 404 for path traversal attempt
    resp_traversal = client.get("/api/v1/packs/..%2F..%2Fetc%2Fpasswd")
    assert resp_traversal.status_code in [404, 422]

    # 404 for very long id
    resp_long = client.get(f"/api/v1/packs/{'a' * 500}")
    assert resp_long.status_code == 404


def test_download_url_endpoint():
    assert client.post("/v1/downloads/first_aid-1.1.0/url").status_code == 404
    resp = client.post("/v1/downloads/programming-1.2.0/url")
    assert resp.status_code == 200
    data = resp.json()
    assert "download_url" in data
    assert data["download_url"].endswith("programming-1.2.0.zip")
    assert "expires_in_seconds" not in data
    assert client.post("/v1/downloads/unknown-99.0/url").status_code == 404


if __name__ == "__main__":
    tests = [
        test_health_endpoint,
        test_openapi_schema_generation,
        test_packs_matches_catalog_json_and_real_zips,
        test_list_packs_no_filter,
        test_list_packs_category_filter,
        test_list_packs_query_filter,
        test_list_packs_pagination_boundaries,
        test_get_pack_by_id,
        test_download_url_endpoint,
    ]
    passed = 0
    failed = 0
    for t in tests:
        try:
            t()
            print(f"[PASS] {t.__name__}")
            passed += 1
        except Exception as e:
            print(f"[FAIL] {t.__name__}: {e}")
            failed += 1
    print(f"\nTotal: {len(tests)}, Passed: {passed}, Failed: {failed}")
    if failed > 0:
        exit(1)
