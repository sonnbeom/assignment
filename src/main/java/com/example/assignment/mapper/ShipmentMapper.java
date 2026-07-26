package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import com.example.assignment.domain.Shipment;

public interface ShipmentMapper {

	Shipment map(Order order);
}
