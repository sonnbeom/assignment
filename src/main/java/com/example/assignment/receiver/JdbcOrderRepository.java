package com.example.assignment.receiver;

import com.example.assignment.domain.Order;
import com.example.assignment.exception.OrderPersistenceException;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class JdbcOrderRepository implements OrderRepository, PendingOrderRepository {

	private static final String INSERT_ORDER_SQL = """
			INSERT INTO ORDER_TB (ORDER_ID, APPLICANT_KEY, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE, STATUS)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
			""";

	private static final String CONFIRM_SENT_SQL = """
			UPDATE ORDER_TB
			SET STATUS = 'N'
			WHERE APPLICANT_KEY = :applicantKey
			AND ORDER_ID IN (:orderIds)
			""";

	private static final String FIND_PENDING_ORDERS_SQL = """
			SELECT ORDER_ID, APPLICANT_KEY, USER_ID, ITEM_ID, NAME, ADDRESS, ITEM_NAME, PRICE
			FROM ORDER_TB
			WHERE APPLICANT_KEY = ?
			AND STATUS = 'N'
			""";

	private final JdbcTemplate jdbcTemplate;
	private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

	@Override
	@Transactional
	public void insertAll(List<Order> orders) {
		try {
			jdbcTemplate.batchUpdate(INSERT_ORDER_SQL, new BatchPreparedStatementSetter() {
				@Override
				public void setValues(PreparedStatement ps, int i) throws SQLException {
					Order order = orders.get(i);
					ps.setString(1, order.getOrderId());
					ps.setString(2, order.getApplicantKey());
					ps.setString(3, order.getUserId());
					ps.setString(4, order.getItemId());
					ps.setString(5, order.getName());
					ps.setString(6, order.getAddress());
					ps.setString(7, order.getItemName());
					ps.setString(8, order.getPrice());
					ps.setNull(9, Types.VARCHAR);
				}

				@Override
				public int getBatchSize() {
					return orders.size();
				}
			});
		} catch (DuplicateKeyException e) {
			throw new OrderPersistenceException("중복된 ORDER_ID가 있습니다.", Order.idsOf(orders), e);
		} catch (DataAccessException e) {
			throw new OrderPersistenceException("ORDER_TB 적재 중 오류가 발생했습니다.", Order.idsOf(orders), e);
		}
	}

	@Override
	@Transactional
	public void confirmSent(List<Order> orders) {
		List<String> orderIds = Order.idsOf(orders);
		String applicantKey = orders.get(0).getApplicantKey();
		MapSqlParameterSource params = new MapSqlParameterSource()
				.addValue("applicantKey", applicantKey)
				.addValue("orderIds", orderIds);

		int updatedRows;
		try {
			updatedRows = namedParameterJdbcTemplate.update(CONFIRM_SENT_SQL, params);
		} catch (DataAccessException e) {
			throw new OrderPersistenceException("ORDER_TB STATUS 갱신 중 오류가 발생했습니다.", orderIds, e);
		}

		if (updatedRows != orders.size()) {
			throw new OrderPersistenceException(
					"STATUS 업데이트 결과가 예상과 다릅니다 (예상 " + orders.size() + "건, 실제 " + updatedRows + "건).",
					orderIds, null);
		}

		for (Order order : orders) {
			order.confirmSent();
		}
	}

	@Override
	public List<Order> findPendingOrders(String applicantKey) {
		return jdbcTemplate.query(
				FIND_PENDING_ORDERS_SQL,
				(rs, rowNum) -> new Order(
						rs.getString("ORDER_ID"),
						rs.getString("APPLICANT_KEY"),
						rs.getString("USER_ID"),
						rs.getString("ITEM_ID"),
						rs.getString("NAME"),
						rs.getString("ADDRESS"),
						rs.getString("ITEM_NAME"),
						rs.getString("PRICE")),
				applicantKey);
	}
}
