-- When each search query was last polled; the poller uses it to decide which queries are due.
ALTER TABLE search_query ADD COLUMN last_polled_at TIMESTAMP WITH TIME ZONE;
