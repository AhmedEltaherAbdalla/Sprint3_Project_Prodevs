package com.shahn.reminders.repo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** In-memory repository that preserves insertion order and replaces duplicate keys. */
public class InMemoryRepository<T, ID> implements Repository<T, ID> {

    private final Function<T, ID> idOf;
    private final Map<ID, T> items = new LinkedHashMap<>();

    public InMemoryRepository(Function<T, ID> idOf) {
        this.idOf = Objects.requireNonNull(idOf, "idOf must not be null");
    }

    @Override
    public void save(T item) {
        Objects.requireNonNull(item, "item must not be null");
        ID id = Objects.requireNonNull(idOf.apply(item), "item id must not be null");
        items.put(id, item);
    }

    @Override
    public Optional<T> findById(ID id) {
        return Optional.ofNullable(items.get(Objects.requireNonNull(id, "id must not be null")));
    }

    @Override
    public List<T> findAll() {
        return Collections.unmodifiableList(new ArrayList<>(items.values()));
    }

    @Override
    public int size() {
        return items.size();
    }
}
