-- LinkedIn searches come from linkedin.yml (ADR 001, "Settings") and are synced into search_query at startup.
-- search_url: the LinkedIn search URL, opened as-is; null for source types that search by keywords.
-- config_key: the search's name in the settings file; null for queries not managed by a settings file.
ALTER TABLE search_query ADD COLUMN search_url VARCHAR(2048);
ALTER TABLE search_query ADD COLUMN config_key VARCHAR(100);
ALTER TABLE search_query ADD CONSTRAINT uq_search_query_source_config_key UNIQUE (source_id, config_key);
