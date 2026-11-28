-- Preserve historical purchases while removing their dependency on the catalog.
ALTER TABLE user_purchases DROP CONSTRAINT user_purchases_book_id_fkey;

DROP TABLE homework_blocks;
DROP TABLE homeworks;
DROP TABLE lesson_content_blocks;
DROP TABLE lessons;
DROP TABLE weeks;
DROP TABLE book_meta;
DROP TABLE books;
