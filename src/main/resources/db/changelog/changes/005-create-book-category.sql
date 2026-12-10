CREATE TABLE book_category (
    book_id     BIGINT NOT NULL CONSTRAINT fk_book_category_book REFERENCES book (id) ON DELETE CASCADE,
    category_id BIGINT NOT NULL CONSTRAINT fk_book_category_category REFERENCES category (id) ON DELETE CASCADE,
    PRIMARY KEY (book_id, category_id)
);

CREATE INDEX ix_book_category_category_id ON book_category (category_id);
