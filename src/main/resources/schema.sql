create table if not exists receipts(
 id varchar(64) primary key, merchant varchar(100) not null, amount_cents bigint not null,
 currency char(3) not null, tax_cents bigint not null, provider varchar(20) not null, primary_failure boolean not null);
create table if not exists outbox(
 receipt_id varchar(64) primary key references receipts(id), state varchar(20) not null, attempts integer not null, last_error varchar(32));
create table if not exists ledger(
 receipt_id varchar(64) primary key references receipts(id), amount_cents bigint not null, currency char(3) not null, tax_cents bigint not null);
