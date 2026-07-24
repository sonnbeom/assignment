package com.example.assignment.receiver;

import com.example.assignment.domain.Order;
import java.util.List;

public interface OrderRepository {

	void insertAll(List<Order> orders);

	void confirmSent(List<Order> orders);
}
