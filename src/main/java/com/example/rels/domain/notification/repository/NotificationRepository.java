package com.example.rels.domain.notification.repository;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.notification.entity.NotificationEntity;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {

	Page<NotificationEntity> findAllByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

	long countByUserIdAndReadAtIsNull(Long userId);

	Optional<NotificationEntity> findByIdAndUserId(Long id, Long userId);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("update NotificationEntity n set n.readAt = :now where n.user.id = :userId and n.readAt is null")
	int markAllRead(@Param("userId") Long userId, @Param("now") LocalDateTime now);

	@Modifying
	@Query("delete from NotificationEntity n where n.createdAt < :before")
	int deleteCreatedBefore(@Param("before") LocalDateTime before);
}
