package com.example.rels.domain.user.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.rels.domain.user.entity.OAuthProvider;
import com.example.rels.domain.user.entity.Role;
import com.example.rels.domain.user.entity.SignupStatus;
import com.example.rels.domain.user.entity.UserEntity;

import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

	/** 한 사용자의 신청을 차례로 처리하려고 사용자 행을 잠근다(같은 시간대 중복 신청 확인용). */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from UserEntity u where u.id = :userId")
	Optional<UserEntity> findByIdForUpdate(@Param("userId") Long userId);

	Optional<UserEntity> findByEmail(String email);

	boolean existsByEmail(String email);

	/** DataGSM 로그인은 학생 계정만 찾는다. 같은 이메일의 구글·카카오 계정을 학생으로 덮어쓰지 않게 한다. */
	Optional<UserEntity> findByEmailAndOauthProviderIsNull(String email);

	Optional<UserEntity> findByOauthProviderAndOauthProviderId(OAuthProvider oauthProvider, String oauthProviderId);

	List<UserEntity> findAllBySignupStatusOrderBySignupRequestedAtAscIdAsc(SignupStatus signupStatus);

	/** 웹 알림용: 역할별 사용자 id(학생회 전원에게 보낼 때). */
	@Query("select u.id from UserEntity u where u.role = :role")
	List<Long> findIdsByRole(@Param("role") Role role);

	/** 웹 알림용: 학번이 있는 가입 완료 학생의 id와 학번만 가져온다. 학번 첫 자리로 학년을 거른다. */
	@Query("""
			select u.id as id, u.studentNumber as studentNumber from UserEntity u
			where u.studentNumber is not null
			and (u.signupStatus is null or u.signupStatus = com.example.rels.domain.user.entity.SignupStatus.APPROVED)
			""")
	List<StudentNumberView> findAllStudentsForNotification();

	interface StudentNumberView {
		Long getId();

		String getStudentNumber();
	}

	/**
	 * 연사자 검색. 이름 일부 또는 학번 일부로 찾는다. 승인 전·거절된 가입 신청자는 뺀다.
	 * 학번 순(학번 없는 선생님·졸업생은 이름 순으로 앞)으로 20명까지 준다.
	 */
	@Query("""
			select u from UserEntity u
			where (lower(u.name) like lower(concat('%', :keyword, '%')) or u.studentNumber like concat('%', :keyword, '%'))
			and (u.signupStatus is null or u.signupStatus = com.example.rels.domain.user.entity.SignupStatus.APPROVED)
			order by u.studentNumber asc, u.name asc
			""")
	List<UserEntity> searchSpeakers(@Param("keyword") String keyword, Pageable pageable);
}

