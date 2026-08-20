#!/bin/bash

# Recon Backend  recon setup variables
export RECON_DB_USERNAME="recon_user"
export DB_PASSWORD="YOUR_DATABASE_PASSWORD"

# SMTP
export RECON_HOST="172.16.11.42"
export RECON_PORT="25"
export RECON_EMAIL_SENDER="reconmaster@familybank.co.ke"
export RECON_EMAIL_USERNAME=""
export RECON_EMAIL_PASSWORD=""

# JWT
export RECON_JWT_SECRET="YOUR_JWT_SECRET"
export RECON_ENCODER_SECRET="YOUR_ENCODER_SECRET"

# IMAP
export IMAP_HOST="YOUR_IMAP_HOST"
export IMAP_PORT="993"

# Logo
export BASE_64_LOGO="YOUR_BASE64_LOGO"

# SFTP encryption
export SFTP_ENCRYPTION_KEY="YOUR_SFTP_ENCRYPTION_KEY"

echo "Recon environment variables loaded."
