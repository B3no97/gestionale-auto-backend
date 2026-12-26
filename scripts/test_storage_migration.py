import unittest

from migrate_supabase_to_r2 import destination_reference, sha256_hex, validate_object_key


class StorageMigrationHelpersTest(unittest.TestCase):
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

    def test_sha256_is_stable(self):
        self.assertEqual(
            sha256_hex(b"synthetic test document"),
            "46afb4977fb2d99547f8d72d86ec1b4ee9cdb2dc7b41940c0aef68b249763515",
        )


if __name__ == "__main__":
    unittest.main()
