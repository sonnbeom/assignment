package com.example.assignment.mapper;

public record MappingExclusion(String userId, String itemId, MappingExclusionReason reason, String message) {
}
