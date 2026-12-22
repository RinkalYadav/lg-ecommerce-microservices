-- Dedicated test schema. Test suite CREATE-DROP is restricted to this exact schema.
CREATE DATABASE IF NOT EXISTS lg_ecommerce_inventory_sprint5_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
-- Create a limited test account separately and grant privileges ONLY on this schema.
-- Never use a production or development database account for destructive tests.
