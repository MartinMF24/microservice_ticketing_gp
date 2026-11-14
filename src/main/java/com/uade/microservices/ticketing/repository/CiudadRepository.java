package com.uade.microservices.ticketing.repository;

import com.uade.microservices.ticketing.model.Ciudad;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repositorio Spring Data JPA para la entidad Ciudad (tabla public.ciudades).
 */
@Repository
public interface CiudadRepository extends JpaRepository<Ciudad, UUID> {
}
