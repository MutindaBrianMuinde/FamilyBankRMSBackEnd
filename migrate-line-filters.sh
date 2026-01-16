#!/bin/bash

# Line Filter Migration Script
# This script migrates the database from legacy single-filter to new multi-filter system

echo "=========================================="
echo "Line Filter Migration Script"
echo "=========================================="
echo ""

# Configuration
DB_NAME="fam_recon_db"
DB_USER="root"
SCRIPT_PATH="src/main/resources/db-migration-line-filters.sql"

echo "Database: $DB_NAME"
echo "User: $DB_USER"
echo "Migration Script: $SCRIPT_PATH"
echo ""

# Check if migration script exists
if [ ! -f "$SCRIPT_PATH" ]; then
    echo "ERROR: Migration script not found at $SCRIPT_PATH"
    exit 1
fi

echo "This will:"
echo "1. Create gfr_line_filter_rules table"
echo "2. Migrate existing line filter configurations"
echo "3. Preserve all existing data"
echo ""

read -p "Do you want to continue? (yes/no): " response

if [ "$response" != "yes" ]; then
    echo "Migration cancelled."
    exit 0
fi

echo ""
echo "Running migration..."
echo ""

# Run the migration
mysql -u $DB_USER -p $DB_NAME < $SCRIPT_PATH

if [ $? -eq 0 ]; then
    echo ""
    echo "=========================================="
    echo "✓ Migration completed successfully!"
    echo "=========================================="
    echo ""
    echo "Next steps:"
    echo "1. Start the application: ./gradlew bootRun"
    echo "2. Test your line filter configurations"
    echo ""
    echo "Note: Old line filter columns remain in the database"
    echo "      for backward compatibility during transition."
    echo ""
else
    echo ""
    echo "=========================================="
    echo "✗ Migration failed!"
    echo "=========================================="
    echo ""
    echo "Please check the error messages above."
    echo ""
    exit 1
fi
