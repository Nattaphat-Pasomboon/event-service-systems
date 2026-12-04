ALTER TABLE user_account
    ADD COLUMN password_hash VARCHAR(100) NOT NULL,
    ADD COLUMN display_name  VARCHAR(100) NOT NULL,
    ADD COLUMN phone         VARCHAR(20),
    ADD COLUMN created_at    DATETIME     NOT NULL;

CREATE TABLE vendor_profile (
    id        CHAR(36)     NOT NULL,
    user_id   CHAR(36)     NOT NULL,
    shop_name VARCHAR(150) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vendor_profile_user (user_id),
    CONSTRAINT fk_vendor_profile_user FOREIGN KEY (user_id) REFERENCES user_account (id)
);
