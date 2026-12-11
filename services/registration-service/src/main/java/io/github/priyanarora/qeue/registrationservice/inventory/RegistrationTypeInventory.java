package io.github.priyanarora.qeue.registrationservice.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;

@Entity
@Table(name = "registration_type_inventory")
public class RegistrationTypeInventory {
    @Id
    private UUID registrationTypeId;

    @Column(nullable = false)
    private UUID eventId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int confirmedCount;

    @Column(nullable = false)
    private boolean active;

    public UUID getRegistrationTypeId() {
        return registrationTypeId;
    }

    public void setRegistrationTypeId(UUID registrationTypeId) {
        this.registrationTypeId = registrationTypeId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public int getConfirmedCount() {
        return confirmedCount;
    }

    public void takeSeat() {
        if (confirmedCount >= capacity) {
            throw new ResponseStatusException(CONFLICT, "Registration type is sold out");
        }

        confirmedCount++;
    }

    // No clamp, as on the event inventory
    public void releaseSeat() {
        confirmedCount--;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int seatsLeft() {
        return capacity - confirmedCount;
    }
}
