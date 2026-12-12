-- The API and entity allow 1000 characters for an activity description; V2 created the column as 100.
ALTER TABLE activities
MODIFY COLUMN description VARCHAR(1000);
