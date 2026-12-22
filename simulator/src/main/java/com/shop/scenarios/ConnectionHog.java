package com.shop.scenarios;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.stereotype.Component;

import com.zaxxer.hikari.HikariDataSource;

import jakarta.annotation.PreDestroy;

@Component
public class ConnectionHog {
    private final DataSource dataSource;
    private final List<Connection> held = new ArrayList<>();

    public ConnectionHog(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public synchronized void start() throws SQLException {
        int poolSize = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
        while (held.size() < poolSize) {
            held.add(dataSource.getConnection());
        }
    }

    public synchronized void release() {
        for (Connection connection : held) {
            try {
                connection.close();
            } catch (SQLException ignored) {

            }
        }
        held.clear();
    }

    public synchronized boolean isActive() {
        return !held.isEmpty();
    }

    @PreDestroy 
    void shutdown() {
        release();
    }
}
