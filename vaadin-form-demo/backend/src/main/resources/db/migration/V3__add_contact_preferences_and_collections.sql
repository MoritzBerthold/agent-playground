ALTER TABLE contacts ADD COLUMN preferred_channel VARCHAR(10);
ALTER TABLE contacts ADD COLUMN contact_window VARCHAR(10);
ALTER TABLE contacts ADD COLUMN email_updates BOOLEAN;
ALTER TABLE contacts ADD COLUMN follow_up_date DATE;
ALTER TABLE contacts ADD COLUMN contact_priority INT;

CREATE TABLE contact_phones (
    contact_id BIGINT NOT NULL REFERENCES contacts(id) ON DELETE CASCADE,
    position INT NOT NULL,
    phone_type VARCHAR(10) NOT NULL,
    phone_number VARCHAR(24) NOT NULL,
    PRIMARY KEY (contact_id, position)
);

CREATE TABLE contact_interests (
    contact_id BIGINT NOT NULL REFERENCES contacts(id) ON DELETE CASCADE,
    position INT NOT NULL,
    interest VARCHAR(20) NOT NULL,
    PRIMARY KEY (contact_id, position)
);

CREATE TABLE contact_references (
    contact_id BIGINT NOT NULL REFERENCES contacts(id) ON DELETE CASCADE,
    reference_kind VARCHAR(20) NOT NULL,
    reference_value VARCHAR(80) NOT NULL,
    PRIMARY KEY (contact_id, reference_kind)
);
