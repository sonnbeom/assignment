package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import java.util.List;

public record OrderMappingResult(List<Order> orders, List<MappingExclusion> excludedItems) {
}
