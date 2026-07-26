package com.example.assignment.receiver;

import com.example.assignment.domain.Shipment;

public interface ShipmentRepository {

	void saveAndConfirmOrder(Shipment shipment);
}
