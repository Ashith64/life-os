---
name: schema-change
description: Checklist for any Room database or event schema change in Life OS.
---
# Schema Change Checklist

Every database or event schema change must update all of the following before completion:

1. **docs/DATA_SCHEMA.md** — Update table, column, index, or event payload definitions and bump `schema_version` if applicable.
2. **Room Entity & Database** — Update `@Entity`, `@Database(version = ...)`, and ensure `room.schemaLocation` exports the new schema JSON.
3. **Room Migration** — Add an explicit `Migration(oldVersion, newVersion)` (never `fallbackToDestructiveMigration`).
4. **Migration Test** — Add/update a `MigrationTestHelper` test covering the migration from the previous version.
5. **Day-File Writer** — Update `DayFileWriter` so regenerated day files (`days/yyyy-MM-dd/*.json*`) reflect the change idempotently.
6. **Importer / Restore** — Update the Drive restore and export importer to handle both old and new `schema_version` records.
7. **Export Data Dictionary** — Update `_meta/data_dictionary.md` generation to document the new/changed fields.
