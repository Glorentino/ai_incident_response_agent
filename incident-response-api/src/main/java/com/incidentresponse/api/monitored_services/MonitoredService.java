package com.incidentresponse.api.monitored_services;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity 
@Table(name = "monitored_services")
public class MonitoredService {
    
    @Id 
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    
    @Column(name = "name", nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false)
    private Environment environment;

    @Embedded
    private Integrations integrations;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MonitoredService() {}

    public MonitoredService(
        String name,
        Environment environment
    ) {
        this(name, environment, Integrations.NONE);
    }

    public MonitoredService(
        String name,
        Environment environment,
        Integrations integrations
    ) {
        this.name = name;
        this.environment = environment;
        this.integrations = integrations;
    }

    public UUID getId() {return id;}
    public String getName() { return name; }
    public Environment getEnvironment() { return environment; }
    // Hibernate loads an embedded value whose columns are all null as null, so this turns it back into NONE
    public Integrations getIntegrations() { return integrations == null ? Integrations.NONE : integrations; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setName(String name) { this.name = name; }
    public void setEnvironment(Environment environment) { this.environment = environment; }
    public void setIntegrations(Integrations integrations) { this.integrations = integrations; }

    /**
     * Tells the model which values to pass to the MCP tools for this service, so it doesn't guess them.
     * A data source that isn't configured is said so, and the model leaves those tools alone.
     */
    public String describeDataSources() {
        Integrations sources = getIntegrations();
        return String.join("\n",
            "Service: " + name + " (" + environment + ")",
            "- Logs: " + describe(sources.logService(), "use service \"%s\" with the log tools"),
            "- Metrics: " + describe(sources.metricsJob(), "use service \"%s\" with the metrics tools"),
            "- Code: " + describe(sources.githubRepository(), "use repository \"%s\" with the GitHub tools"));
    }

    private static String describe(String value, String usage) {
        return value == null ? "not configured for this service; don't use those tools" : usage.formatted(value);
    }
}
