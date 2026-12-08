# Deploy Web-Nhac to Railway with Aiven MySQL

## 1. Prepare the database

Create an Aiven for MySQL service and copy its host, port, database name, user, and password from **Overview → Connection information**. Hibernate creates the entity tables when the app starts (`hibernate.hbm2ddl.auto=update`).

Do not load demo data into the Aiven or production database. `src/main/resources/db/data-to-test.sql` is only for a separate development database; it resets catalog rows with IDs `1` through `27` and creates sample customer accounts that can sign in for development. Their credentials are development-only.

`src/main/resources/db/test-all.sql` remains the SQL Server version. Do not run it against Aiven MySQL.

## 2. Push the project to GitHub

Commit and push the project, including the root `Dockerfile`, to a GitHub repository that Railway can access.

## 3. Create the Railway service

In Railway, create a project from the GitHub repository. Railway detects the root `Dockerfile`, builds the WAR, and runs it in Tomcat 10.1 with Java 21. Add these service variables before the app starts:

```text
DB_URL=jdbc:mysql://<AIVEN_HOST>:<AIVEN_PORT>/<AIVEN_DATABASE>?sslMode=REQUIRED
DB_USER=<AIVEN_USER>
DB_PASSWORD=<AIVEN_PASSWORD>
ADMIN_BOOTSTRAP_EMAIL=<YOUR_ADMIN_EMAIL>
ADMIN_BOOTSTRAP_PASSWORD=<UNIQUE_SECRET_AT_LEAST_8_CHARACTERS>
SOUNDORA_SMTP_HOST=smtp.gmail.com
SOUNDORA_SMTP_PORT=587
SOUNDORA_SMTP_USERNAME=<SENDER_EMAIL>
SOUNDORA_SMTP_PASSWORD=<SMTP_APP_PASSWORD>
SOUNDORA_SMTP_FROM=<SENDER_EMAIL>
```

SMTP settings are required to deliver signup verification codes. New customer accounts remain unable to sign in until the one-time six-digit code is confirmed; the code expires after 10 minutes. Never commit the real SMTP or bootstrap values.

On startup, the app creates the initial administrator only when no usable admin account exists. The password is stored as an Argon2id hash. After the first successful deployment, remove `ADMIN_BOOTSTRAP_EMAIL` and `ADMIN_BOOTSTRAP_PASSWORD` from Railway and redeploy. Keep the database credentials in Railway variables as well; do not commit real values to this file.

If an earlier deployment loaded the old demo seed, remove its sample accounts and related sample orders before bootstrapping the real administrator. Run this only when these IDs still identify fixture data:

```sql
DELETE FROM review WHERE review_id LIKE 'sample-review-%'
   OR user_id IN ('admin-001', 'sample-user-002', 'sample-user-003', 'sample-user-004', 'sample-user-005');
DELETE FROM deposit WHERE order_id LIKE 'sample-order-%';
DELETE FROM payment WHERE order_id LIKE 'sample-order-%';
DELETE FROM order_history WHERE order_id LIKE 'sample-order-%';
DELETE FROM order_line_item WHERE order_id LIKE 'sample-order-%';
DELETE FROM orders WHERE order_id LIKE 'sample-order-%';
DELETE FROM cart_line_item WHERE cart_id LIKE 'sample-cart-%';
DELETE FROM cart WHERE cart_id LIKE 'sample-cart-%';
DELETE FROM wishlist_item
WHERE user_id IN ('admin-001', 'sample-user-002', 'sample-user-003', 'sample-user-004', 'sample-user-005');
DELETE FROM users
WHERE user_id IN ('admin-001', 'sample-user-002', 'sample-user-003', 'sample-user-004', 'sample-user-005');
```

This removes only the identified fixture accounts and their sample orders. The next deployment can then create the real admin from the one-time bootstrap variables.

In **Settings → Networking**, generate a public domain. The Docker command configures Tomcat to use Railway's injected `PORT` value.

## 4. Open the site

Wait for the deployment to report success, then open the generated Railway domain. Check the deployment logs if the service fails to start; a typo in a database variable is a common first-deploy cause.

Railway's Free plan has a small monthly usage credit, so this setup is suitable for a demo and may not keep the app running continuously at no cost.
