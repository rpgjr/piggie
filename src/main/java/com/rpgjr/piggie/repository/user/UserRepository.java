package com.rpgjr.piggie.repository.user;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.rpgjr.piggie.enums.Role;
import com.rpgjr.piggie.model.entity.user.User;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByIdAndDeletedAtIsNull(Long id);

    Optional<User> findByUsernameAndDeletedAtIsNull(String username);

    /** Includes removed users: a username stays reserved after a soft delete. */
    boolean existsByUsername(String username);

    List<User> findAllByDeletedAtIsNullOrderByUsername();

    Optional<User> findFirstByRoleAndDeletedAtIsNull(Role role);
}
