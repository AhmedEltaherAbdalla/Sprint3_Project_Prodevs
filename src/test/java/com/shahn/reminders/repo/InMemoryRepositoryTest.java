package com.shahn.reminders.repo;

import com.shahn.reminders.domain.Customer;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryRepositoryTest {
    @Test void savesAndFindsByIdUsingMethodReference() {
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        Customer customer = new Customer("C-1", "Mostafa", "01000000000", false);
        customers.save(customer);
        assertEquals(customer, customers.findById("C-1").orElseThrow());
    }

    @Test void returnsEmptyWhenIdDoesNotExist() {
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        assertTrue(customers.findById("missing").isEmpty());
    }

    @Test void replacesDuplicateIdWithoutChangingInsertionOrder() {
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        Customer first = new Customer("C-1", "First", "010", false);
        Customer second = new Customer("C-2", "Second", "011", false);
        Customer replacement = new Customer("C-1", "Updated", "012", false);
        customers.save(first);
        customers.save(second);
        customers.save(replacement);
        assertEquals(List.of(replacement, second), customers.findAll());
        assertEquals(2, customers.size());
    }

    @Test void findAllCannotBeModified() {
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        customers.save(new Customer("C-1", "Mostafa", "010", false));
        assertThrows(UnsupportedOperationException.class,
                () -> customers.findAll().add(new Customer("C-2", "Ali", "011", false)));
    }

    @Test void rejectsNullKeyFunctionAndNullItem() {
        assertThrows(NullPointerException.class, () -> new InMemoryRepository<Customer, String>(null));
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        assertThrows(NullPointerException.class, () -> customers.save(null));
    }
}
