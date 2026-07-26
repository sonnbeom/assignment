package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import com.example.assignment.domain.Shipment;
import org.springframework.stereotype.Component;

@Component
public class ShipmentMapperImpl implements ShipmentMapper {

	private final ShipmentIdGenerator shipmentIdGenerator;

	public ShipmentMapperImpl(ShipmentIdGenerator shipmentIdGenerator) {
		this.shipmentIdGenerator = shipmentIdGenerator;
	}

	@Override
	public Shipment map(Order order) {
		return new Shipment(
				shipmentIdGenerator.generate(),
				order.getApplicantKey(),
				order.getOrderId(),
				order.getItemId(),
				order.getAddress());
	}
}
