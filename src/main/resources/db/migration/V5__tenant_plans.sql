-- Subscription plan per tenant; it decides the tenant's API rate limit.
ALTER TABLE tenants ADD COLUMN plan varchar(20) NOT NULL DEFAULT 'FREE';
ALTER TABLE tenants ADD CONSTRAINT ck_tenants_plan CHECK (plan IN ('FREE', 'PRO'));
