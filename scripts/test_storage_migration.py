import io
import unittest
from argparse import Namespace
from unittest.mock import patch

from scripts.report_foto_orfane import percorso_da_url
from scripts.migrate_supabase_to_r2 import (
    destination_reference,
    migrate_object,
    sha256_hex,
    validate_object_key,
    validate_mode_and_confirmation,
    BUCKETS,
    run,
)


class MissingObject(Exception):
    response = {"ResponseMetadata": {"HTTPStatusCode": 404}}


class FakeR2:
    def __init__(self):
        self.objects = {}

    def head_object(self, Bucket, Key):
        if (Bucket, Key) not in self.objects:
            raise MissingObject()
        return {"ContentLength": len(self.objects[(Bucket, Key)])}

    def put_object(self, Bucket, Key, Body, **kwargs):
        self.objects[(Bucket, Key)] = Body

    def get_object(self, Bucket, Key):
        return {"Body": io.BytesIO(self.objects[(Bucket, Key)])}


class StorageMigrationHelpersTest(unittest.TestCase):
    def test_mode_accepts_only_dry_run_and_apply(self):
        self.assertEqual(validate_mode_and_confirmation("dry_run"), "dry_run")
        self.assertEqual(validate_mode_and_confirmation("apply", "APPLY-R2-MIGRATION"), "apply")
        for mode in ("", "DRY_RUN", "preview", "delete"):
            with self.subTest(mode=mode):
                with self.assertRaises(ValueError):
                    validate_mode_and_confirmation(mode)

    def test_apply_requires_exact_confirmation(self):
        for confirmation in ("", "apply-r2-migration", "APPLY-R2-MIGRATION ", "yes"):
            with self.subTest(confirmation=confirmation):
                with self.assertRaises(ValueError):
                    validate_mode_and_confirmation("apply", confirmation)

    def test_dry_run_rejects_apply_confirmation(self):
        with self.assertRaises(ValueError):
            validate_mode_and_confirmation("dry_run", "APPLY-R2-MIGRATION")

    def test_only_the_two_authorized_buckets_are_configured(self):
        self.assertEqual(BUCKETS, {
            "images": ("auto-images", "auto-images"),
            "documents": ("admin-documents", "admin-documents"),
        })

    def test_dry_run_is_local_and_does_not_require_credentials_or_network(self):
        with patch("scripts.migrate_supabase_to_r2.required_environment",
                   side_effect=AssertionError("dry_run must not read configuration")):
            self.assertEqual(
                run(Namespace(mode="dry_run", confirmation="", bucket="all", limit=None, report="unused.json")),
                0,
            )

    def test_public_image_reference_uses_configured_domain(self):
        self.assertEqual(
            destination_reference("images", "auto-vetrina/10-auto/1_0.jpg", "https://img.example.test/"),
            "https://img.example.test/auto-vetrina/10-auto/1_0.jpg",
        )

    def test_private_document_reference_is_marked_as_r2(self):
        self.assertEqual(
            destination_reference("documents", "amministrazione/123/file.pdf", ""),
            "r2:amministrazione/123/file.pdf",
        )

    def test_rejects_traversal_and_empty_segments(self):
        for key in ("../file.pdf", "/absolute/file.pdf", "folder//file.pdf", "folder/../file.pdf", ""):
            with self.subTest(key=key):
                with self.assertRaises(ValueError):
                    validate_object_key(key)

    def test_orphan_audit_parses_legacy_supabase_url(self):
        url = "https://project.supabase.co/storage/v1/object/public/auto-images/auto-vetrina/10/1.jpg"
        self.assertEqual(percorso_da_url(url, "auto-images", "supabase"), "auto-vetrina/10/1.jpg")

    def test_orphan_audit_parses_r2_public_url(self):
        url = "https://images.example.test/auto-vetrina/10/1.jpg?cache=1"
        self.assertEqual(percorso_da_url(url, "auto-images", "r2", "https://images.example.test/"),
                         "auto-vetrina/10/1.jpg")

    def test_sha256_is_stable(self):
        self.assertEqual(
            sha256_hex(b"synthetic test document"),
            "46afb4977fb2d99547f8d72d86ec1b4ee9cdb2dc7b41940c0aef68b249763515",
        )

    def test_upload_and_readback_verification_then_idempotent_retry(self):
        client = FakeR2()
        content = b"synthetic private document"
        with patch("scripts.migrate_supabase_to_r2.download_supabase_object", return_value=(content, "application/pdf")):
            first = migrate_object(
                client, "https://supabase.example.test", "fake-key", "admin-documents",
                "admin-documents", "amministrazione/123/file.pdf", "", "documents",
            )
            second = migrate_object(
                client, "https://supabase.example.test", "fake-key", "admin-documents",
                "admin-documents", "amministrazione/123/file.pdf", "", "documents",
            )

        self.assertEqual(first["status"], "uploaded-and-verified")
        self.assertEqual(second["status"], "already-present")
        self.assertEqual(first["sha256"], sha256_hex(content))
        self.assertEqual(len(client.objects), 1)

    def test_refuses_to_overwrite_existing_object_with_different_hash(self):
        client = FakeR2()
        key = "amministrazione/123/file.pdf"
        client.objects[("admin-documents", key)] = b"wrong bytes"
        with patch("scripts.migrate_supabase_to_r2.download_supabase_object", return_value=(b"right bytes", "application/pdf")):
            with self.assertRaises(RuntimeError):
                migrate_object(
                    client, "https://supabase.example.test", "fake-key", "admin-documents",
                    "admin-documents", key, "", "documents",
                )
        self.assertEqual(client.objects[("admin-documents", key)], b"wrong bytes")


if __name__ == "__main__":
    unittest.main()
