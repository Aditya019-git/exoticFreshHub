# ExoticFresh Pune — Java Spring Boot Platform

Modular Java Spring Boot 3.4 (Java 21) monolith for ExoticFresh Pune.

## Running Locally
```powershell
mvn spring-boot:run
```
Open **http://localhost:8080** in your browser.

## Role-Based Login (Mobile + WhatsApp OTP)
In local development (before plugging in live Meta WhatsApp Cloud API credentials), every 6-digit verification code is printed **only in the Spring Boot terminal console** so the web UI stays 100% clean for client demos.

- **Super Admin (initial owner account):** Sign in with mobile **`9822000001`** (configurable in `src/main/resources/application.yml` under `exoticfresh.super-admin.phone`).
  - Automatically opens the **Operations Portal** (Left Sidebar + Right Active Workspace).
  - Use **Team & Roles** to create `Admin Staff`, `Warehouse Staff`, or `Delivery Manager` accounts (customers cannot be created there).
- **Customers:** Browse freely first, then sign in with **any other 10-digit Indian mobile number** (e.g., `9822456789`) → verify the console OTP → complete simple onboarding (Name, optional Email, Pune Address + Landmark + Pincode + optional GPS / Google Maps Link / OpenStreetMap pin).
  - Customers only ever see the **Customer Storefront**, **My Orders**, and **My Account** (never any admin menus).
  - Sessions persist for **30 days** via a signed `HttpOnly` JWT cookie (`ef_session`).
