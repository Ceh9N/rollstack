package dev.rollstack.round;

import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for rounds. Containers are stored numbered from 1; the engine indexes them from 0. */
@Repository
class RoundRepository {

    private static final String ROUND_COLUMNS = """
            r.id, r.order_id, r.seed, r.container_count, r.status, r.is_simulated, r.started_at, r.finished_at,
            (select max(v.version) from plan_version v where v.round_id = r.id) as latest_version
            """;

    private static final RowMapper<Round> ROUND = (rs, row) -> new Round(
            rs.getLong("id"),
            rs.getString("order_id"),
            rs.getLong("seed"),
            rs.getInt("container_count"),
            RoundStatus.valueOf(rs.getString("status")),
            rs.getBoolean("is_simulated"),
            instant(rs, "started_at"),
            instant(rs, "finished_at"),
            rs.getInt("latest_version"));

    private final JdbcClient jdbc;

    RoundRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    long insertRound(String orderId, long seed, int containerCount, Instant startedAt) {
        long id = jdbc.sql("""
                        insert into round (order_id, seed, container_count, status, started_at)
                        values (?, ?, ?, 'IN_PROGRESS', ?) returning id""")
                .params(orderId, seed, containerCount, timestamp(startedAt))
                .query(Long.class).single();
        for (int number = 1; number <= containerCount; number++) {
            jdbc.sql("insert into round_container (round_id, number) values (?, ?)").params(id, number).update();
        }
        return id;
    }

    long insertUnit(long roundId, Product product) {
        Dimensions size = product.size();
        return jdbc.sql("""
                        insert into round_unit (round_id, sku, name, width_mm, depth_mm, height_mm, weight_grams,
                                                fragile, max_load_on_top_grams)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning id""")
                .params(roundId, product.sku(), product.name(), size.width(), size.depth(), size.height(),
                        product.weightGrams(), product.fragile(),
                        product.limitsLoad() ? product.maxLoadOnTopGrams() : null)
                .query(Long.class).single();
    }

    long insertVersion(long roundId, int version, PlanReason reason, Integer closedContainer, Instant createdAt) {
        return jdbc.sql("""
                        insert into plan_version (round_id, version, reason, closed_container, created_at)
                        values (?, ?, ?, ?, ?) returning id""")
                .params(roundId, version, reason.name(), closedContainer, timestamp(createdAt))
                .query(Long.class).single();
    }

    void insertPlaced(long versionId, long unitId, int step, Placement placement) {
        jdbc.sql("""
                        insert into planned_unit (plan_version_id, unit_id, step, container, x_mm, y_mm, z_mm, turned)
                        values (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(versionId, unitId, step, placement.container() + 1,
                        placement.x(), placement.y(), placement.z(), placement.turned())
                .update();
    }

    void insertUnplaced(long versionId, long unitId) {
        jdbc.sql("insert into planned_unit (plan_version_id, unit_id) values (?, ?)").params(versionId, unitId).update();
    }

    void insertPick(long unitId, long roundId, long versionId, int containerNumber, Instant pickedAt) {
        jdbc.sql("""
                        insert into pick (unit_id, round_id, plan_version_id, container, picked_at)
                        values (?, ?, ?, ?, ?)""")
                .params(unitId, roundId, versionId, containerNumber, timestamp(pickedAt))
                .update();
    }

    Optional<Round> find(long id) {
        return jdbc.sql("select " + ROUND_COLUMNS + " from round r where r.id = ?").param(id).query(ROUND).optional();
    }

    /** Locks the round row until the transaction ends, so changes to one round happen one at a time. */
    Optional<Round> lock(long id) {
        Optional<Long> locked = jdbc.sql("select id from round where id = ? for update").param(id)
                .query(Long.class).optional();
        return locked.flatMap(this::find);
    }

    List<Round> recent(int limit) {
        return jdbc.sql("select " + ROUND_COLUMNS + " from round r order by r.started_at desc, r.id desc limit ?")
                .param(limit).query(ROUND).list();
    }

    List<ContainerState> containers(long roundId) {
        return jdbc.sql("select number, closed_at, close_reason from round_container where round_id = ? order by number")
                .param(roundId)
                .query((rs, row) -> new ContainerState(rs.getInt("number"), instant(rs, "closed_at"),
                        rs.getString("close_reason") == null ? null : CloseReason.valueOf(rs.getString("close_reason"))))
                .list();
    }

    void closeContainer(long roundId, int number, CloseReason reason, Instant closedAt) {
        jdbc.sql("""
                        update round_container set closed_at = ?, close_reason = ?
                        where round_id = ? and number = ? and closed_at is null""")
                .params(timestamp(closedAt), reason.name(), roundId, number).update();
    }

    void complete(long roundId, Instant finishedAt) {
        jdbc.sql("update round set status = 'COMPLETED', finished_at = ? where id = ?")
                .params(timestamp(finishedAt), roundId).update();
        jdbc.sql("""
                        update round_container set closed_at = ?, close_reason = 'ROUND_COMPLETED'
                        where round_id = ? and closed_at is null""")
                .params(timestamp(finishedAt), roundId).update();
    }

    /**
     * Loads a plan version. A unit counts as picked when it was picked while this
     * version or an earlier one was current, so old versions show the state they had.
     */
    Optional<PlanVersion> plan(long roundId, int version) {
        record Header(long id, PlanReason reason, Integer closedContainer, Instant createdAt) {
        }
        Optional<Header> header = jdbc.sql("""
                        select id, reason, closed_container, created_at from plan_version
                        where round_id = ? and version = ?""")
                .params(roundId, version)
                .query((rs, row) -> new Header(rs.getLong("id"), PlanReason.valueOf(rs.getString("reason")),
                        (Integer) rs.getObject("closed_container"), instant(rs, "created_at")))
                .optional();
        return header.map(h -> new PlanVersion(h.id(), version, h.reason(), h.closedContainer(), h.createdAt(),
                units(h.id(), version)));
    }

    private List<PlannedUnit> units(long versionId, int version) {
        return jdbc.sql("""
                        select u.id, u.sku, u.name, u.width_mm, u.depth_mm, u.height_mm, u.weight_grams, u.fragile,
                               u.max_load_on_top_grams, pu.step, pu.container, pu.x_mm, pu.y_mm, pu.z_mm, pu.turned,
                               exists (select 1 from pick p join plan_version pv on pv.id = p.plan_version_id
                                       where p.unit_id = u.id and pv.version <= ?) as picked
                        from planned_unit pu join round_unit u on u.id = pu.unit_id
                        where pu.plan_version_id = ?
                        order by pu.step nulls last, u.id""")
                .params(version, versionId)
                .query(RoundRepository::plannedUnit)
                .list();
    }

    private static PlannedUnit plannedUnit(ResultSet rs, int row) throws SQLException {
        Product product = new Product(rs.getString("sku"), rs.getString("name"),
                new Dimensions(rs.getInt("width_mm"), rs.getInt("depth_mm"), rs.getInt("height_mm")),
                rs.getInt("weight_grams"), rs.getBoolean("fragile"), loadLimit(rs));
        Integer step = (Integer) rs.getObject("step");
        Placement placement = null;
        if (step != null) {
            boolean turned = rs.getBoolean("turned");
            placement = new Placement(rs.getInt("container") - 1, product, rs.getInt("x_mm"), rs.getInt("y_mm"),
                    rs.getInt("z_mm"), turned ? product.size().turned() : product.size(), turned);
        }
        return new PlannedUnit(rs.getLong("id"), product, step, placement, rs.getBoolean("picked"));
    }

    private static int loadLimit(ResultSet rs) throws SQLException {
        Integer grams = (Integer) rs.getObject("max_load_on_top_grams");
        return grams == null ? Product.UNLIMITED : grams;
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
