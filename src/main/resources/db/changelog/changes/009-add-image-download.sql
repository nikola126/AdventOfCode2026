ALTER TABLE image
    ADD COLUMN sha256        VARCHAR(64),
    ADD COLUMN content_type  VARCHAR(100),
    ADD COLUMN downloaded_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX ix_image_sha256 ON image (sha256);
