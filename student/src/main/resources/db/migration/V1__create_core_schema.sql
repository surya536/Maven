-- Fresh-database baseline. Existing installations should baseline at version 4
-- after verifying that all four migration stages are already represented.
CREATE TABLE student (
    id INT NOT NULL AUTO_INCREMENT,
    name VARCHAR(255) NOT NULL,
    rollno BIGINT NOT NULL,
    qualification VARCHAR(255) NOT NULL,
    course VARCHAR(255) NOT NULL,
    `year` INT NOT NULL,
    hall_ticket_no BIGINT NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE app_users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(190) NOT NULL,
    password VARCHAR(100) NOT NULL,
    role VARCHAR(30) NOT NULL DEFAULT 'ROLE_USER',
    PRIMARY KEY (id),
    CONSTRAINT uk_app_users_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE student_audit_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_email VARCHAR(190) NOT NULL,
    event_action VARCHAR(40) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id VARCHAR(64) NOT NULL,
    occurred_at TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_student_audit_resource (resource_type, resource_id),
    INDEX idx_student_audit_occurred (occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
