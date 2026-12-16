package com.incidentresponse.api.monitored_services;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.incidentresponse.api.monitored_services.dto.CreateMonitoredServiceRequest;
import com.incidentresponse.api.shared.ConflictException;

class MonitoredServiceServiceTest {

    private final MonitoredServiceRepository repository = mock(MonitoredServiceRepository.class);
    private final MonitoredServiceService service = new MonitoredServiceService(repository);

    /** A mock makes the race happen every time: the check finds nothing, but the insert hits the constraint. */
    @Test
    void create_duplicateSavedAfterCheck_throwsConflict() {
        CreateMonitoredServiceRequest request = mock(CreateMonitoredServiceRequest.class);
        when(request.getName()).thenReturn("payment-service");
        when(request.getEnvironment()).thenReturn(Environment.PRODUCTION);
        when(repository.existsByNameAndEnvironment("payment-service", Environment.PRODUCTION)).thenReturn(false);
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatThrownBy(() -> service.create(request))
            .isInstanceOf(ConflictException.class)
            .hasMessage("Service already exists: payment-service (PRODUCTION)");
    }
}
