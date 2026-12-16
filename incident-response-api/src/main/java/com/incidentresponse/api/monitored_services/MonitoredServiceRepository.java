package com.incidentresponse.api.monitored_services;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MonitoredServiceRepository extends JpaRepository<MonitoredService, UUID> {
    boolean existsByNameAndEnvironment(String name, Environment environment);

}
