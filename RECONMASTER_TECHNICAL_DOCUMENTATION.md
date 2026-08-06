# ReconMaster Technical Documentation

## Family Bank Reconciliation Solution - Technical Handover Document

---

## Document Information

| Field                 | Details                             |
| --------------------- | ----------------------------------- |
| **Document Title**    | ReconMaster Technical Documentation |
| **Client**            | Family Bank Kenya                   |
| **Solution Provider** | E&M Technology House                |
| **Version**           | 1.0.0                               |
| **Date**              | August 2026                         |
| **Document Type**     | Technical Handover Documentation    |

---

## Table of Contents

1. [Introduction](#1-introduction)
2. [System Overview](#2-system-overview)
3. [Installation Guide](#3-installation-guide)
4. [Configuration Guide](#4-configuration-guide)
5. [Usage Guide](#5-usage-guide)
6. [API Documentation](#6-api-documentation)
7. [Deployment](#7-deployment)
8. [Support and Maintenance](#8-support-and-maintenance)
9. [Glossary](#9-glossary)

---

## 1. Introduction

### 1.1 Purpose

This technical documentation provides a comprehensive guide for the ReconMaster reconciliation solution deployed at Family Bank Kenya. The document serves as a reference for:

- Technical teams responsible for system maintenance and administration
- IT infrastructure teams managing server environments
- DevOps engineers handling deployments and updates
- Database administrators overseeing data management
- Security teams ensuring compliance and access control

The ReconMaster solution automates the reconciliation of financial transactions across multiple channels, settlement partners, and payment networks, significantly reducing manual effort and improving accuracy in the bank's operations.

### 1.2 Scope

This document covers the technical aspects of the ReconMaster system including:

- **System Architecture**: Backend and frontend components, their interactions, and data flow
- **Technology Stack**: Complete listing of frameworks, libraries, and tools used
- **Installation Procedures**: Step-by-step deployment instructions for both production and staging environments
- **Configuration Management**: System parameters, environment variables, and external service integrations
- **Security Implementation**: Authentication mechanisms, authorization policies, and data protection measures
- **Operational Guidelines**: Monitoring, logging, troubleshooting, and maintenance procedures

**Out of Scope:**

- End-user functional documentation (covered in separate User Manual)
- API endpoint specifications (covered in separate API Documentation)
- Business process documentation

### 1.3 Audience

This document is intended for:

| Audience                    | Purpose                                                               |
| --------------------------- | --------------------------------------------------------------------- |
| **System Administrators**   | Server setup, configuration, and day-to-day operations                |
| **Database Administrators** | Database management, backups, and performance tuning                  |
| **DevOps Engineers**        | Deployment automation, CI/CD pipelines, and infrastructure management |
| **Security Officers**       | Security audit, compliance verification, and access control review    |
| **Technical Support**       | Troubleshooting, issue resolution, and system monitoring              |
| **Integration Teams**       | Understanding system interfaces for external integrations             |

---

## 2. System Overview

### 2.1 Architecture

The ReconMaster system follows a modern three-tier architecture with clear separation of concerns:

#### 2.1.1 High-Level Architecture

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                              CLIENT LAYER                                    │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                    Angular 20 Frontend Application                    │   │
│  │         (Single Page Application with Material Design UI)            │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                    │                                         │
│                              HTTPS/REST                                      │
└────────────────────────────────────┼────────────────────────────────────────┘
                                     │
┌────────────────────────────────────┼────────────────────────────────────────┐
│                           WEB SERVER LAYER                                   │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                         NGINX Web Server                             │   │
│  │              (Reverse Proxy, SSL Termination, Static Files)          │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
└────────────────────────────────────┼────────────────────────────────────────┘
                                     │
┌────────────────────────────────────┼────────────────────────────────────────┐
│                         APPLICATION LAYER                                    │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                 Spring Boot 3.5 Backend Application                  │   │
│  │     (REST API, Business Logic, Reconciliation Engine, Security)      │   │
│  │                         Port: 3324                                   │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
└────────────────────────────────────┼────────────────────────────────────────┘
                                     │
┌────────────────────────────────────┼────────────────────────────────────────┐
│                           DATA LAYER                                         │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                   PostgreSQL Database Server                         │   │
│  │              (Relational Data Storage, ACID Compliance)              │   │
│  │                         Port: 5432                                   │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────────────────────────┘
```

#### 2.1.2 Backend Module Architecture

The backend application is organized into the following core modules:

| Module                 | Description                                                                                    |
| ---------------------- | ---------------------------------------------------------------------------------------------- |
| **Auth**               | Authentication, authorization, user management, role-based access control, policies            |
| **ReconEngine**        | Core reconciliation processing engine with matching algorithms and variance detection          |
| **StandardConfigs**    | System configurations including modules, currencies, GL maintenance, matching rules            |
| **Settlements**        | Settlement processing for various channels (Visa, Kenswitch, Pesalink, Interswitch, IMTS, KRA) |
| **Dashboard**          | Analytics, reporting, and system monitoring dashboards                                         |
| **Auditing**           | Comprehensive audit trail and activity logging                                                 |
| **NotificationEngine** | Real-time notifications via WebSocket and email alerts                                         |
| **Summary**            | Reconciliation summary generation and reporting                                                |
| **VarianceCheck**      | Variance analysis and exception handling                                                       |
| **Utils**              | Shared utilities including file readers, SFTP, email, encryption                               |

#### 2.1.3 Frontend Module Architecture

The Angular frontend is structured with the following modules:

| Module             | Description                                                         |
| ------------------ | ------------------------------------------------------------------- |
| **Authentication** | Login, OTP verification, password management, session handling      |
| **Admin**          | Administrative functions including user management, roles, policies |
| **Dashboard**      | Main dashboard, system monitoring, audit trail viewing              |
| **Configurations** | Module configurations, matching rules, file configs, schedulers     |
| **Shared**         | Reusable components, services, directives, and pipes                |
| **Core**           | Guards, interceptors, and core services                             |

### 2.2 Technologies Used

#### 2.2.1 Backend Technologies

| Technology                | Version  | Purpose                                   |
| ------------------------- | -------- | ----------------------------------------- |
| **Java**                  | 21 (LTS) | Primary programming language              |
| **Spring Boot**           | 3.5.7    | Application framework                     |
| **Spring Security**       | 6.x      | Authentication and authorization          |
| **Spring Data JPA**       | 3.x      | Database access and ORM                   |
| **Hibernate**             | 6.x      | JPA implementation                        |
| **Kotlin**                | 2.2.20   | Supplementary language support            |
| **JWT (JSON Web Tokens)** | 0.11.5   | Token-based authentication                |
| **Lombok**                | 1.18.34  | Code generation and boilerplate reduction |
| **ModelMapper**           | 3.1.1    | Object mapping                            |
| **Jasypt**                | 3.0.5    | Configuration encryption                  |
| **Apache POI**            | 5.4.0    | Excel file processing                     |
| **OpenCSV**               | 5.7.1    | CSV file processing                       |
| **iText PDF**             | 7.2.3    | PDF generation                            |
| **JasperReports**         | 6.17.0   | Report generation                         |
| **Caffeine**              | 3.1.8    | In-memory caching                         |
| **JSch**                  | 0.2.20   | SFTP file transfers                       |
| **Playwright**            | 1.58.0   | Web automation                            |

#### 2.2.2 Frontend Technologies

| Technology           | Version | Purpose                     |
| -------------------- | ------- | --------------------------- |
| **Angular**          | 20.3.16 | Frontend framework          |
| **TypeScript**       | 5.7.3   | Programming language        |
| **Angular Material** | 20.2.14 | UI component library        |
| **Angular CDK**      | 20.2.14 | Component development kit   |
| **NgRx**             | -       | State management            |
| **RxJS**             | 7.5.1   | Reactive programming        |
| **Bootstrap**        | 5.3.8   | CSS framework               |
| **Tailwind CSS**     | 4.1.18  | Utility-first CSS framework |
| **NgX-Datatable**    | 22.0.0  | Data grid component         |
| **NgX-Charts**       | 23.1.0  | Charting library            |
| **ApexCharts**       | 5.3.6   | Advanced charting           |
| **ECharts**          | 5.4.1   | Interactive charts          |
| **SweetAlert2**      | 11.7.23 | Alert dialogs               |
| **STOMP.js**         | 7.3.0   | WebSocket communication     |
| **xlsx**             | 0.18.5  | Excel file handling         |
| **jsPDF**            | 3.0.4   | PDF generation              |
| **PapaParse**        | 5.4.1   | CSV parsing                 |

#### 2.2.3 Infrastructure Technologies

| Technology                   | Version      | Purpose                      |
| ---------------------------- | ------------ | ---------------------------- |
| **PostgreSQL**               | 16.x (LTS)   | Primary relational database  |
| **NGINX**                    | 1.26.x (LTS) | Web server and reverse proxy |
| **Red Hat Enterprise Linux** | 9.x          | Server operating system      |
| **Gradle**                   | 8.x          | Build automation             |

#### 2.2.4 Security Technologies

| Technology               | Purpose                  |
| ------------------------ | ------------------------ |
| **Spring Security**      | Framework security       |
| **JWT Tokens**           | Stateless authentication |
| **BCrypt**               | Password hashing         |
| **BouncyCastle**         | Cryptographic operations |
| **OWASP HTML Sanitizer** | XSS prevention           |
| **Jasypt**               | Configuration encryption |
| **SSL/TLS**              | Transport layer security |

#### 2.2.5 External Integrations

The system integrates with the following external services and networks:

| Integration             | Purpose                       |
| ----------------------- | ----------------------------- |
| **Visa**                | Card transaction settlements  |
| **Kenswitch**           | National payment switch       |
| **Pesalink**            | Real-time bank transfers      |
| **Interswitch**         | Card network processing       |
| **IMTS**                | International money transfers |
| **KRA**                 | Tax remittance reconciliation |
| **SFTP Servers**        | Secure file transfers         |
| **SMTP/IMAP**           | Email notifications           |
| **Microsoft Graph API** | Office 365 email integration  |
| **Google Gmail API**    | Gmail integration             |

---

## 3. Installation Guide

### 3.1 Prerequisites

Before installing the ReconMaster system, ensure the following prerequisites are met:

#### 3.1.1 Software Prerequisites

| Software                       | Minimum Version | Recommended Version | Notes                          |
| ------------------------------ | --------------- | ------------------- | ------------------------------ |
| **Java Development Kit (JDK)** | 21              | 21 (LTS)            | OpenJDK or Oracle JDK          |
| **PostgreSQL**                 | 15.x            | 16.x (LTS)          | Primary database               |
| **NGINX**                      | 1.24.x          | 1.26.x (LTS)        | Web server                     |
| **Python**                     | 3.8+            | 3.11+               | Required for auxiliary scripts |
| **Node.js**                    | 20.x            | 22.x (LTS)          | For frontend build only        |

#### 3.1.2 Operating System

- **Supported**: Red Hat Enterprise Linux 8.x, 9.x; CentOS Stream 8, 9; Rocky Linux 8, 9; AlmaLinux 8, 9
- **Recommended**: Red Hat Enterprise Linux 9.x with latest security patches

#### 3.1.3 Network Requirements

- Open ports: 3324 (backend API), 80/443 (NGINX), 5432 (PostgreSQL - internal only)
- SFTP access to external settlement file servers
- SMTP/IMAP access for email notifications
- Internet access for external API integrations

### 3.2 System Requirements

#### 3.2.1 Minimum Requirements (Up to 1 Million Daily Transactions)

| Resource    | Specification      |
| ----------- | ------------------ |
| **CPU**     | 4 cores (2.5 GHz+) |
| **RAM**     | 16 GB              |
| **Storage** | 200 GB SSD         |
| **Network** | 1 Gbps             |

#### 3.2.2 Recommended Requirements (1-5 Million Daily Transactions)

| Resource    | Specification               |
| ----------- | --------------------------- |
| **CPU**     | 8 cores (3.0 GHz+)          |
| **RAM**     | 24-32 GB                    |
| **Storage** | 500 GB SSD (NVMe preferred) |
| **Network** | 1 Gbps dedicated            |

#### 3.2.3 High-Volume Requirements (5+ Million Daily Transactions)

| Resource     | Specification                                |
| ------------ | -------------------------------------------- |
| **CPU**      | 16+ cores (3.0 GHz+)                         |
| **RAM**      | 64 GB                                        |
| **Storage**  | 1 TB+ NVMe SSD (RAID configuration)          |
| **Network**  | 10 Gbps                                      |
| **Database** | Dedicated PostgreSQL server with replication |

### 3.3 Installation Steps

#### 3.3.1 Backend Installation

The backend can be deployed using two methods:

- **Method A**: Home directory deployment (manual management via SSH)
- **Method B**: Systemd service deployment (automatic start/restart)

##### Common Prerequisites (Both Methods)

**Step 1: Install Required System Packages**

```bash
# Update system packages
sudo dnf update -y

# Install Java 21
sudo dnf install java-21-openjdk java-21-openjdk-devel -y

# Install Python and dependencies
sudo dnf install python3 python3-pip ghostscript -y

# Verify installations
java -version
python3 --version
```

---

##### Method A: Home Directory Deployment (Current Implementation)

This method deploys the backend to a user's home directory and requires manual management via SSH. This is the current deployment approach at Family Bank.

**Step 1: Create Application Directory Structure**

```bash
# Create directories in the reconmaster user's home directory
mkdir -p ~/reconmaster
mkdir -p ~/reconmaster/resources
mkdir -p ~/reconmaster/resources/airtime
mkdir -p ~/reconmaster/resources/atm
mkdir -p ~/reconmaster/resources/nostro
mkdir -p ~/reconmaster/resources/IMT
mkdir -p ~/reconmaster/resources/interswitch
mkdir -p ~/reconmaster/resources/visa
mkdir -p ~/reconmaster/resources/exceptions
mkdir -p ~/reconmaster/logs
mkdir -p ~/reconmaster/logs/event-logs
mkdir -p ~/reconmaster/logs/exceptions
mkdir -p ~/reconmaster/logs/user
```

**Step 2: Deploy Backend JAR File**

```bash
# Copy the JAR file to the application directory
cp emt-recon-server.jar ~/reconmaster/

# Copy configuration files
cp application.yml ~/reconmaster/
cp application.properties ~/reconmaster/
```

**Step 3: Start the Backend Application**

```bash
# Navigate to the application directory
cd ~/reconmaster

# Start the application in the background using nohup
nohup java -Xms2g -Xmx8g -jar emt-recon-server.jar > app.log 2>&1 &

# Verify the application is running
ps aux | grep emt-recon-server

# View logs
tail -f app.log
```

**Step 4: Stopping the Application**

```bash
# Find the process ID
ps aux | grep emt-recon-server

# Stop the application (replace <PID> with actual process ID)
kill <PID>

# Or force stop if needed
kill -9 <PID>
```

**Step 5: Restarting the Application**

```bash
# Stop the running instance
pkill -f emt-recon-server.jar

# Wait a moment for the process to terminate
sleep 5

# Start the application again
cd ~/reconmaster
nohup java -Xms2g -Xmx8g -jar emt-recon-server.jar > app.log 2>&1 &
```

> **Note:** With this method, if the server reboots, the application will NOT start automatically. You must SSH into the server and manually start the application.

---

##### Method B: Systemd Service Deployment (Recommended for Production)

This method deploys the backend as a systemd service, enabling automatic start on boot and automatic restart on failure.

**Step 1: Create Application Directory Structure**

```bash
# Create main application directory
sudo mkdir -p /opt/reconmaster
sudo mkdir -p /opt/reconmaster/backend
sudo mkdir -p /opt/reconmaster/logs
sudo mkdir -p /opt/reconmaster/resources

# Create resource subdirectories
sudo mkdir -p /opt/reconmaster/resources/airtime
sudo mkdir -p /opt/reconmaster/resources/atm
sudo mkdir -p /opt/reconmaster/resources/nostro
sudo mkdir -p /opt/reconmaster/resources/IMT
sudo mkdir -p /opt/reconmaster/resources/interswitch
sudo mkdir -p /opt/reconmaster/resources/visa
sudo mkdir -p /opt/reconmaster/resources/exceptions
sudo mkdir -p /opt/reconmaster/logs/event-logs
sudo mkdir -p /opt/reconmaster/logs/exceptions
sudo mkdir -p /opt/reconmaster/logs/user

# Create a dedicated system user (if not exists)
sudo useradd -r -s /bin/false reconmaster

# Set ownership
sudo chown -R reconmaster:reconmaster /opt/reconmaster
```

**Step 2: Deploy Backend JAR File**

```bash
# Copy the JAR file to the application directory
sudo cp emt-recon-server.jar /opt/reconmaster/backend/

# Copy configuration files
sudo cp application.yml /opt/reconmaster/backend/
sudo cp application.properties /opt/reconmaster/backend/

# Set proper ownership
sudo chown -R reconmaster:reconmaster /opt/reconmaster/backend/
```

**Step 3: Create Systemd Service**

Create the service file `/etc/systemd/system/reconmaster.service`:

```ini
[Unit]
Description=ReconMaster Backend Service
After=network.target postgresql.service

[Service]
Type=simple
User=reconmaster
Group=reconmaster
WorkingDirectory=/opt/reconmaster/backend
ExecStart=/usr/bin/java -Xms2g -Xmx8g -jar emt-recon-server.jar
Restart=always
RestartSec=10
StandardOutput=append:/opt/reconmaster/logs/app.log
StandardError=append:/opt/reconmaster/logs/app-error.log

[Install]
WantedBy=multi-user.target
```

**Step 4: Enable and Start the Service**

```bash
# Reload systemd configuration
sudo systemctl daemon-reload

# Enable service to start on boot
sudo systemctl enable reconmaster

# Start the service
sudo systemctl start reconmaster

# Verify service status
sudo systemctl status reconmaster
```

**Step 5: Managing the Service**

```bash
# Stop the service
sudo systemctl stop reconmaster

# Restart the service
sudo systemctl restart reconmaster

# View service logs
sudo journalctl -u reconmaster -f

# Check if service is enabled
sudo systemctl is-enabled reconmaster
```

> **Benefits of Systemd Deployment:**
>
> - Automatic start on server boot
> - Automatic restart on application crash (RestartSec=10)
> - Centralized log management via journald
> - Easy service management with systemctl commands
> - Proper process isolation and resource management

#### 3.3.2 Frontend Installation

**Step 1: Install NGINX**

```bash
# Install NGINX
sudo dnf install nginx -y

# Enable and start NGINX
sudo systemctl enable nginx
sudo systemctl start nginx
```

**Step 2: Deploy Frontend Distribution**

```bash
# Create frontend directory
sudo mkdir -p /var/www/reconmaster

# Extract the frontend distribution
sudo unzip dist_uat.zip -d /var/www/reconmaster/

# Set proper ownership
sudo chown -R nginx:nginx /var/www/reconmaster
```

**Step 3: Configure NGINX**

Create NGINX configuration file `/etc/nginx/conf.d/reconmaster.conf`:

```nginx
server {
    listen 80;
    server_name reconmaster.familybank.co.ke;
    return 301 https://$server_name$request_uri;
}

server {
    listen 443 ssl http2;
    server_name reconmaster.familybank.co.ke;

    ssl_certificate /etc/nginx/ssl/reconmaster.crt;
    ssl_certificate_key /etc/nginx/ssl/reconmaster.key;

    root /var/www/reconmaster/dist/main/browser;
    index index.html;

    location / {
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:3324;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location /ws/ {
        proxy_pass http://127.0.0.1:3324;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection "upgrade";
    }
}
```

**Step 4: Apply NGINX Configuration**

```bash
# Test NGINX configuration
sudo nginx -t

# Reload NGINX
sudo systemctl reload nginx
```

#### 3.3.3 Database Setup

**Step 1: Install PostgreSQL**

```bash
# Install PostgreSQL 16
sudo dnf install postgresql16-server postgresql16 -y

# Initialize database
sudo /usr/pgsql-16/bin/postgresql-16-setup initdb

# Enable and start PostgreSQL
sudo systemctl enable postgresql-16
sudo systemctl start postgresql-16
```

**Step 2: Create Database and User**

```bash
# Connect to PostgreSQL
sudo -u postgres psql

# Create database and user
CREATE DATABASE fam_recon_db;
CREATE USER recon_user WITH ENCRYPTED PASSWORD 'your_secure_password';
GRANT ALL PRIVILEGES ON DATABASE fam_recon_db TO recon_user;
\q
```

**Step 3: Configure PostgreSQL for Performance**

Edit `/var/lib/pgsql/16/data/postgresql.conf`:

```
# Memory settings (adjust based on available RAM)
shared_buffers = 4GB
effective_cache_size = 12GB
work_mem = 256MB
maintenance_work_mem = 1GB

# Connection settings
max_connections = 200

# Write-ahead logging
wal_buffers = 64MB
checkpoint_completion_target = 0.9
```

#### 3.3.4 Complete System Restart Procedure

##### Method A: Home Directory Deployment Restart

For systems using the home directory deployment method:

```bash
# Stop NGINX and PostgreSQL services
sudo systemctl stop nginx
sudo systemctl stop postgresql-16

# Stop the backend application
pkill -f emt-recon-server.jar

# Wait for processes to terminate
sleep 5

# Start services in order
sudo systemctl start postgresql-16
sleep 5

# Start the backend application
cd ~/reconmaster
nohup java -Xms2g -Xmx8g -jar emt-recon-server.jar > app.log 2>&1 &
sleep 10

# Start NGINX
sudo systemctl start nginx

# Verify all services are running
sudo systemctl status postgresql-16
ps aux | grep emt-recon-server
sudo systemctl status nginx
```

##### Method B: Systemd Service Deployment Restart

For systems using the systemd service deployment method:

```bash
# Stop all services
sudo systemctl stop reconmaster
sudo systemctl stop nginx
sudo systemctl stop postgresql-16

# Start services in order
sudo systemctl start postgresql-16
sleep 5
sudo systemctl start reconmaster
sleep 10
sudo systemctl start nginx

# Verify all services are running
sudo systemctl status postgresql-16
sudo systemctl status reconmaster
sudo systemctl status nginx
```

---

## 4. Configuration Guide

### 4.1 Configuration Parameters

#### 4.1.1 Backend Configuration (application.yml)

The backend application uses YAML-based configuration with the following key parameters:

| Parameter                                    | Description             | Default Value                                 |
| -------------------------------------------- | ----------------------- | --------------------------------------------- |
| `server.port`                                | Application server port | 3324                                          |
| `spring.datasource.url`                      | Database connection URL | jdbc:postgresql://localhost:5432/fam_recon_db |
| `spring.datasource.username`                 | Database username       | recon_user                                    |
| `spring.datasource.hikari.maximum-pool-size` | Max DB connections      | 20                                            |
| `jwt.jwtExpirationMinutes`                   | JWT token expiry        | 50 minutes                                    |
| `jwt.refreshTokenDays`                       | Refresh token validity  | 7 days                                        |
| `recon.execution.timeout-minutes`            | Recon job timeout       | 30 minutes                                    |

#### 4.1.2 JVM Configuration

Recommended JVM parameters for production:

| Parameter              | Description       | Recommended Value        |
| ---------------------- | ----------------- | ------------------------ |
| `-Xms`                 | Initial heap size | 2g (minimum)             |
| `-Xmx`                 | Maximum heap size | 8g (adjust based on RAM) |
| `-XX:+UseG1GC`         | Garbage collector | G1 (recommended)         |
| `-XX:MaxGCPauseMillis` | Max GC pause      | 200                      |

### 4.2 Environment Setup

#### 4.2.1 Required Environment Variables

| Variable                 | Description                | Example                      |
| ------------------------ | -------------------------- | ---------------------------- |
| `JAVA_HOME`              | Java installation path     | /usr/lib/jvm/java-21-openjdk |
| `RECONMASTER_HOME`       | Application home directory | /opt/reconmaster             |
| `SPRING_PROFILES_ACTIVE` | Active Spring profile      | production                   |

#### 4.2.2 Linux System Configuration

**File Descriptor Limits** - Edit `/etc/security/limits.conf`:

```
reconmaster soft nofile 65536
reconmaster hard nofile 65536
```

**Kernel Parameters** - Edit `/etc/sysctl.conf`:

```
net.core.somaxconn = 65535
net.ipv4.tcp_max_syn_backlog = 65535
vm.swappiness = 10
```

### 4.3 External Services Integration

#### 4.3.1 Email Configuration

The system supports multiple email providers for notifications:

| Provider          | Configuration Required                       |
| ----------------- | -------------------------------------------- |
| **SMTP**          | Host, port, username, password, TLS settings |
| **Microsoft 365** | Graph API credentials, tenant ID             |
| **Gmail**         | OAuth2 credentials, refresh tokens           |

#### 4.3.2 SFTP Integration

Settlement files are retrieved via SFTP from various partners:

| Configuration         | Description                    |
| --------------------- | ------------------------------ |
| `sftp.ssh-key-path`   | Path to SSH private key        |
| Host-specific configs | Defined per settlement partner |

#### 4.3.3 Database Optimization

For high-volume environments, configure Hibernate batch processing:

| Parameter                   | Purpose           | Recommended Value |
| --------------------------- | ----------------- | ----------------- |
| `hibernate.jdbc.batch_size` | Batch insert size | 20000             |
| `hibernate.jdbc.fetch_size` | Fetch size        | 10000             |
| `hibernate.order_inserts`   | Order inserts     | true              |
| `hibernate.order_updates`   | Order updates     | true              |

---

## 5. Usage Guide

### 5.1 User Authentication

The ReconMaster system implements a comprehensive multi-factor authentication system:

#### 5.1.1 Authentication Flow

1. **Initial Login**: User provides email and password
2. **Password Validation**: System validates credentials against encrypted password store
3. **OTP Generation**: One-time password sent to registered email
4. **OTP Verification**: User enters OTP to complete authentication
5. **Token Issuance**: JWT access token and refresh token issued
6. **Session Management**: Token-based session with automatic refresh

#### 5.1.2 Password Policy

The system enforces the following password requirements:

- Minimum length: 8 characters
- Must contain uppercase and lowercase letters
- Must contain at least one number
- Must contain at least one special character
- Password history: Last 5 passwords cannot be reused
- Maximum password age: Configurable (default: 90 days)

#### 5.1.3 Session Management

| Feature            | Description                             |
| ------------------ | --------------------------------------- |
| **Token Expiry**   | Access tokens expire after 50 minutes   |
| **Refresh Tokens** | Valid for 7 days                        |
| **Single Session** | New login invalidates previous sessions |
| **Idle Timeout**   | Configurable frontend idle detection    |

### 5.2 Core Functionality

#### 5.2.1 Reconciliation Modules

The system supports reconciliation across multiple channels:

| Module                    | Description                                     |
| ------------------------- | ----------------------------------------------- |
| **ATM Reconciliation**    | ATM transaction matching and variance detection |
| **POS Reconciliation**    | Point of sale terminal reconciliation           |
| **Visa Settlements**      | Card network settlement processing              |
| **Kenswitch**             | National switch transaction reconciliation      |
| **Pesalink**              | Real-time bank transfer reconciliation          |
| **Interswitch**           | Card processing network settlements             |
| **IMTS**                  | International money transfer reconciliation     |
| **Float Reconciliation**  | Branch float and cash management                |
| **Nostro Reconciliation** | Correspondent bank account reconciliation       |

#### 5.2.2 Configuration Modules

| Module                      | Purpose                                                    |
| --------------------------- | ---------------------------------------------------------- |
| **Module Types**            | Define reconciliation module categories and types          |
| **File Configurations**     | Configure file formats, delimiters, column mappings        |
| **Global File Reader**      | Universal file parsing engine for multiple formats         |
| **Matching Configurations** | Define transaction matching rules and criteria             |
| **Summary Report Configs**  | Configure reconciliation summary reports and computations  |
| **Status Classification**   | Define reconciliation status rules and conditions          |
| **GL Maintenance**          | General ledger account mappings and configurations         |
| **Currency Configs**        | Multi-currency support and exchange rates                  |
| **Scheduler Configs**       | Automated job scheduling for file retrieval and processing |
| **Source Locations**        | SFTP and file source configurations                        |

**Global File Reader**

The Global File Reader is a powerful universal file parsing engine that supports:

- **Multiple File Formats**: TXT, CSV, XLSX, XLS, XML files
- **Flexible Parsing Methods**: Delimited (column-based) and Fixed-Width (position-based) parsing
- **Dynamic Column Mapping**: Configurable column-to-field mappings without code changes
- **Line Filtering**: Rule-based filtering to process specific transaction lines
- **Balance Extraction**: Automatic extraction of opening/closing balances from files
- **Multi-Sheet Support**: Process multiple sheets from Excel workbooks
- **Character Encoding**: Automatic charset detection (UTF-8, ISO-8859-1, Windows-1252)
- **File Value Binding**: Extract header/footer values and apply to all transactions
- **RRN Building**: Configurable reference number construction from multiple fields

**Matching Configurations**

Matching configurations define how transactions from different sources are matched:

- **Matching Rules**: Multiple rule sets with configurable priority
- **Transaction Pair Identifiers**: Define which fields identify matching transaction pairs
- **Duplicate Key Identifiers**: Rules to detect and handle duplicate transactions
- **Charge Identifiers**: Configuration for identifying and matching fee/charge transactions
- **Per-Module Configuration**: Each reconciliation module has its own matching configuration

**Summary Report Configurations**

Summary configurations define how reconciliation reports are generated:

- **Summary Computation Tree**: Define calculation logic for summary figures
- **Custom Balances**: Configure additional balance fields for reporting
- **Status Aggregation**: Group and summarize transactions by reconciliation status
- **Movement Section**: Configure transaction movement reporting
- **Branch Mode**: Support for branch-level or consolidated summaries
- **Header Configuration**: Customizable report headers and orientation

**Status Classification Configurations**

Status classification defines rules for categorizing reconciliation results:

- **Status Conditions**: Rule-based conditions to assign reconciliation statuses
- **Priority-Based Processing**: Statuses evaluated in configured priority order
- **Condition Types**: Support for multiple operation types:
  - DATE_COMPARISON - Compare date fields
  - TEXT_PREFIX, TEXT_SUFFIX, TEXT_CONTAINS, TEXT_EQUALS - Text matching
  - REGEX_PATTERN_MATCH - Regular expression matching
  - AMOUNT_DIFF - Amount variance comparison
  - NUMERIC_COMPARISON - Numeric field comparisons
- **Condition Categories**: SOURCE, DESTINATION, SOURCE_VS_SOURCE, DESTINATION_VS_DESTINATION, SOURCE_VS_DESTINATION
- **Carried Forward**: Configure which statuses carry forward to next reconciliation period
- **Manual Matching Support**: Flag statuses that require manual intervention

### 5.3 Advanced Features

#### 5.3.1 Automated Scheduling

The system supports cron-based scheduling for:

- Automated file retrieval from SFTP servers
- Scheduled reconciliation execution
- Report generation and distribution
- Data archival and cleanup

#### 5.3.2 Real-Time Notifications

- WebSocket-based real-time updates
- Email notifications for critical events
- Dashboard alerts for reconciliation status

#### 5.3.3 Export Capabilities

- Excel export (XLSX format)
- CSV export
- PDF report generation
- JasperReports integration

### 5.4 Troubleshooting

#### 5.4.1 Audit Trail

The ReconMaster system implements a comprehensive multi-layer auditing framework consisting of three core components:

**1. Audit Trail Module**

The primary audit trail captures all user activities and system operations with the following data points:

| Field         | Description                                                        |
| ------------- | ------------------------------------------------------------------ |
| `timestamp`   | Event date and time                                                |
| `userEmail`   | User who performed the action (masked for privacy in file logs)    |
| `moduleType`  | Affected module (e.g., AUTHENTICATION, ATM_RECON, VISA_SETTLEMENT) |
| `serviceType` | Specific service within the module                                 |
| `eventType`   | Type of event (see supported types below)                          |
| `status`      | Event status (SUCCESS, FAILURE)                                    |
| `activity`    | Detailed description of the activity                               |
| `metadata`    | Additional event context stored as JSON                            |
| `ipAddress`   | Client IP address (supports proxy detection via X-Forwarded-For)   |
| `deviceId`    | Client device identifier (User-Agent)                              |
| `httpMethod`  | HTTP method used (GET, POST, PUT, DELETE)                          |
| `endpoint`    | API endpoint accessed                                              |

**Supported Event Types:**

- CREATE, READ, UPDATE, DELETE - Standard CRUD operations
- ACTIVATE, DEACTIVATE - Status changes
- LOCK, LOGIN, LOGOUT - Authentication events
- EXPORT, IMPORT, DOWNLOAD - Data transfer operations
- APPROVE, REJECT - Workflow approval actions
- INITIATE, COMPLETE, FAILED - Process lifecycle events
- VERIFY, PREVIEW - Validation operations

**2. Entity Audit (JPA Auditing)**

Automatic tracking of entity-level changes using Spring Data JPA auditing:

- Tracks `created_by`, `created_at`, `updated_by`, `updated_at` for all audited entities
- Integrated with Spring Security to capture the authenticated user automatically

**3. Exception Logger**

Dedicated exception logging service that captures:

- Exception details with full stack traces
- User email at time of exception
- Client IP address
- Timestamp of occurrence
- Logs stored in yearly files for long-term retention

**Audit Log Storage:**

- **Database Storage**: All audit events persisted to PostgreSQL for querying and reporting
- **File-Based Logs**: Configurable file output with granularity options (DAILY, HOURLY, MINUTELY, SECONDLY)
- **Log File Location**: Configurable via `audit.log.time.path` property
- **File Naming Convention**: `auditlog-{granularity}-{timestamp}.log`

#### 5.4.2 Application Logs

Logs are stored in the following locations:

| Log Type               | Location                          | Purpose                     |
| ---------------------- | --------------------------------- | --------------------------- |
| **Application Logs**   | /opt/reconmaster/logs/app.log     | General application logging |
| **Exception Logs**     | /opt/reconmaster/logs/exceptions/ | Error and exception details |
| **User Activity Logs** | /opt/reconmaster/logs/user/       | Per-user request logs       |
| **Event Logs**         | /opt/reconmaster/logs/event-logs/ | System event tracking       |
| **Audit Logs**         | Database + file system            | Compliance audit trail      |

#### 5.4.3 Common Issues and Solutions

| Issue                      | Possible Cause                          | Solution                              |
| -------------------------- | --------------------------------------- | ------------------------------------- |
| Login failures             | Expired token, invalid credentials      | Clear browser cookies, reset password |
| Slow reconciliation        | Large file size, insufficient resources | Increase JVM heap, optimize database  |
| File upload errors         | File format mismatch                    | Verify file configuration settings    |
| WebSocket disconnection    | Network issues, timeout                 | Check network, increase timeout       |
| Database connection errors | Pool exhaustion                         | Increase connection pool size         |

---

## 6. API Documentation

### 6.1 Endpoints Overview

For detailed API endpoint documentation, including request/response formats, refer to the **separate API Documentation document**.

The API is accessible via Swagger UI at:

```
https://<server-address>/swagger-ui/index.html
```

### 6.2 Authentication and Authorization

#### 6.2.1 Security Implementation

The system implements a layered security approach:

**1. JWT-Based Authentication**

- Access tokens (short-lived): Used for API authentication
- Refresh tokens (long-lived): Used to obtain new access tokens
- Token structure includes user email, role, and OTP authentication status

**2. Role-Based Access Control (RBAC)**

- Users are assigned to roles
- Roles are linked to policies
- Policies contain granular permissions

**3. Policy-Based Authorization**

- Each API endpoint is protected by specific permissions
- Permissions are grouped into policies
- Policies are assigned to roles
- Users inherit permissions through their role assignment

#### 6.2.2 Security Flow

```
User Login → Password Validation → OTP Verification → JWT Token Issued
                                                            ↓
API Request → JWT Validation → Role/Policy Check → Permission Verified → Access Granted
```

#### 6.2.3 Token Structure

| Claim              | Description                                                |
| ------------------ | ---------------------------------------------------------- |
| `sub`              | User email (subject)                                       |
| `ROLE`             | User's assigned role                                       |
| `type`             | Token type (access_token, refresh_token, OTP_access_token) |
| `iat`              | Issued at timestamp                                        |
| `exp`              | Expiration timestamp                                       |
| `otpAuthenticated` | Whether OTP was verified                                   |

#### 6.2.4 Permission Categories

Permissions are organized by module and action:

- `VIEW_*` - Read access permissions
- `CREATE_*` - Create/add permissions
- `EDIT_*` - Modify permissions
- `DELETE_*` - Delete permissions
- `APPROVE_*` - Approval workflow permissions
- `REJECT_*` - Rejection workflow permissions

---

## 7. Deployment

### 7.1 Deployment Process

#### 7.1.1 Backend Deployment

**Step 1: Build the Application**

```bash
# Navigate to project directory
cd /path/to/fam-recon-master-backend

# Build the JAR file
./gradlew bootjar

# The JAR file will be created at:
# build/libs/emt-recon-server.jar
```

**Step 2: Deploy to Server**

```bash
# Stop the current service
sudo systemctl stop reconmaster

# Backup current JAR
sudo cp /opt/reconmaster/backend/emt-recon-server.jar \
    /opt/reconmaster/backend/emt-recon-server.jar.backup

# Deploy new JAR
sudo cp build/libs/emt-recon-server.jar /opt/reconmaster/backend/

# Start the service
sudo systemctl start reconmaster

# Verify deployment
sudo systemctl status reconmaster
```

#### 7.1.2 Frontend Deployment

**Step 1: Build Frontend Distribution**

```bash
# Navigate to frontend project
cd /path/to/fam-recon-master-frontend

# Install dependencies (if needed)
npm install

# Build for production
ng build --configuration=production

# Create distribution archive
cd dist
zip -r dist_production.zip main/
```

**Step 2: Deploy to NGINX**

```bash
# Backup current deployment
sudo mv /var/www/reconmaster/dist /var/www/reconmaster/dist.backup

# Extract new distribution
sudo unzip dist_production.zip -d /var/www/reconmaster/

# Set ownership
sudo chown -R nginx:nginx /var/www/reconmaster

# Reload NGINX
sudo systemctl reload nginx
```

### 7.2 Release Notes

For detailed release notes and version history, refer to the **Release Notes document** maintained separately.

### 7.3 Known Issues and Limitations

| Issue                      | Description                                  | Workaround                       |
| -------------------------- | -------------------------------------------- | -------------------------------- |
| Large file processing      | Files > 500MB may require additional memory  | Increase JVM heap or split files |
| Concurrent reconciliations | Heavy concurrent load may impact performance | Schedule during off-peak hours   |
| Browser compatibility      | Optimized for modern browsers                | Use Chrome, Firefox, or Edge     |

---

## 8. Support and Maintenance

### 8.1 Troubleshooting Guide

#### 8.1.1 Service Health Checks

```bash
# Check backend health
curl http://localhost:3324/actuator/health

# Check database connectivity
psql -U recon_user -d fam_recon_db -c "SELECT 1;"

# Check NGINX status
sudo nginx -t
sudo systemctl status nginx
```

#### 8.1.2 Log Analysis

```bash
# View application logs
tail -f /opt/reconmaster/logs/app.log

# Search for errors
grep -i "error\|exception" /opt/reconmaster/logs/app.log

# View recent user activity
ls -lt /opt/reconmaster/logs/user/
```

#### 8.1.3 Performance Monitoring

The system exposes Spring Actuator endpoints for monitoring:

| Endpoint            | Purpose                   |
| ------------------- | ------------------------- |
| `/actuator/health`  | Application health status |
| `/actuator/info`    | Application information   |
| `/actuator/metrics` | Performance metrics       |

### 8.2 Frequently Asked Questions (FAQs)

**Q: How do I reset a user's password?**
A: Use the forgot password feature or contact system administrator to trigger a password reset email.

**Q: What happens if the reconciliation job times out?**
A: The job will be marked as failed. Increase the `recon.execution.timeout-minutes` parameter or split the data.

**Q: How are reconciliation files archived?**
A: Processed files are moved to archive directories. Configure retention policies as needed.

**Q: Can the system handle multiple currencies?**
A: Yes, the currency configuration module supports multiple currencies with exchange rate management.

### 8.3 Contact Information

| Contact Type                | Details                   |
| --------------------------- | ------------------------- |
| **Solution Provider**       | Emtech House              |
| **Technical Support Email** | support@emtechhouse.co.ke |
| **Website**                 | https://emtechhouse.co.ke |

---

## 9. Glossary

### 9.1 Terms and Definitions

| Term                    | Definition                                                                                      |
| ----------------------- | ----------------------------------------------------------------------------------------------- |
| **Reconciliation**      | The process of comparing two sets of records to ensure they match and identifying discrepancies |
| **Settlement**          | The process of transferring funds between financial institutions to complete transactions       |
| **Variance**            | A discrepancy or difference found during reconciliation                                         |
| **GL (General Ledger)** | The main accounting record of a company's financial transactions                                |
| **Nostro Account**      | A bank account held in a foreign bank in the currency of that country                           |
| **Float**               | Cash held at branches or ATMs before being deposited or reconciled                              |
| **SFTP**                | Secure File Transfer Protocol - secure method for transferring files                            |
| **JWT**                 | JSON Web Token - compact, URL-safe means of representing claims                                 |
| **OTP**                 | One-Time Password - temporary code for authentication                                           |
| **RBAC**                | Role-Based Access Control - restricts access based on user roles                                |
| **Kenswitch**           | Kenya's national payment switch infrastructure                                                  |
| **Pesalink**            | Real-time interbank transfer service in Kenya                                                   |
| **Interswitch**         | African payment and transaction processing company                                              |
| **IMTS**                | International Money Transfer Service                                                            |
| **Maker-Checker**       | Workflow requiring one user to initiate and another to approve                                  |
| **Cron**                | Time-based job scheduler in Unix-like operating systems                                         |
| **Hibernate**           | Object-relational mapping framework for Java                                                    |
| **Spring Boot**         | Java-based framework for creating stand-alone applications                                      |
| **Angular**             | TypeScript-based web application framework                                                      |
| **PostgreSQL**          | Open-source relational database management system                                               |
| **NGINX**               | High-performance HTTP server and reverse proxy                                                  |

---

## Document Revision History

| Version | Date        | Author       | Changes         |
| ------- | ----------- | ------------ | --------------- |
| 1.0.0   | August 2026 | Emtech House | Initial release |

---

_This document is confidential and intended for Family Bank Kenya internal use only._

_© 2026 Emtech House. All rights reserved._
