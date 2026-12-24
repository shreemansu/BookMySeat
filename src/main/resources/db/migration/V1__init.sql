create table users(
    id                BIGSERIAL primary key ,
    email             varchar(255) not null unique ,
    full_name         varchar(255) not null
);

create table shows(
    id                BIGSERIAL primary key ,
    movie_name        varchar(255) not null ,
    theatre_name      varchar(255) not null ,
    city              varchar(255) not null ,
    screen_name       varchar(255) not null ,
    start_time        timestamptz not null ,
    end_time          timestamptz not null
);

create table bookings(
    id                bigserial primary key ,
    user_id           bigint not null references users(id),
    shows_id          bigint not null references shows(id),
    total_amount      numeric(10,2) not null ,
    status            varchar(20) not null ,
    expires_at        TIMESTAMPTZ    NOT NULL,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

create table show_seats(
    id                bigserial primary key ,
    shows_id          bigint not null references shows(id),
    seat_number       varchar(10) not null ,
    category          varchar(20) not null ,
    price             numeric(10,2) not null ,
    status            varchar(20) not null default 'AVAILABLE',
    locked_by         bigint references bookings(id),
    lock_expires_at   timestamptz,
    unique (shows_id,seat_number)
);

create table booking_history(
    booking_id        bigint not null references bookings(id),
    show_seat_id      bigint not null references show_seats(id),
    price             numeric(10,2) not null,
    PRIMARY KEY (booking_id, show_seat_id)
);

CREATE INDEX IF NOT EXISTS idx_bookings_pending_expires ON bookings (expires_at) WHERE status = 'PENDING';
CREATE INDEX IF NOT EXISTS idx_bookings_user_id ON bookings (user_id);
CREATE INDEX IF NOT EXISTS idx_bookings_shows_id ON bookings (shows_id);
CREATE INDEX IF NOT EXISTS idx_show_seats_locked_by ON show_seats (locked_by) WHERE locked_by IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_booking_history_show_seat_id ON booking_history (show_seat_id);

