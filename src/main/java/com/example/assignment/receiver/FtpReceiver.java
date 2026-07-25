package com.example.assignment.receiver;

import com.example.assignment.domain.Order;
import java.util.List;

public interface FtpReceiver {

	void send(List<Order> orders, int connectTimeoutMs, int dataTimeoutMs);
}
