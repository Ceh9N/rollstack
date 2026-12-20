-- Most weight that may rest on a unit, including what rests on that in turn.
-- Null means no limit. Units stored before this column existed were planned with the
-- old rule, nothing on top of a fragile unit, so they get a limit of 0 when fragile.
alter table round_unit add column max_load_on_top_grams int check (max_load_on_top_grams >= 0);

update round_unit set max_load_on_top_grams = 0 where fragile;
