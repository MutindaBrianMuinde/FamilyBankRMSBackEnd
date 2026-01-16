#!/bin/bash

# Migration script to remove gfr_line_filters table
# Date: 2026-01-16

DB_NAME="fam_recon_db"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SQL_FILE="$SCRIPT_DIR/src/main/resources/db-migration-remove-gfr-line-filters.sql"

echo "========================================="
echo "GFR Line Filters Table Removal Migration"
echo "========================================="
echo ""
echo "This will:"
echo "  1. Drop old foreign key from gfr_line_filter_rules"
echo "  2. Add new filetype_config_id column"
echo "  3. Migrate data from line_filter_id to filetype_config_id"
echo "  4. Add new foreign key constraint"
echo "  5. Drop gfr_line_filters table"
echo ""
read -p "Enter MySQL root password: " -s MYSQL_PASSWORD
echo ""

echo "Running migration..."
mysql -u root -p"$MYSQL_PASSWORD" "$DB_NAME" < "$SQL_FILE"

if [ $? -eq 0 ]; then
    echo ""
    echo "✓ Migration completed successfully!"
    echo ""
    echo "Summary:"
    mysql -u root -p"$MYSQL_PASSWORD" -e "SELECT COUNT(*) AS total_line_filter_rules FROM gfr_line_filter_rules;" "$DB_NAME"
    echo ""
else
    echo ""
    echo "✗ Migration failed. Please check the error messages above."
    echo ""
    exit 1
fi
