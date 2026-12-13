package com.yensf.market.user;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
public interface UserRepository extends JpaRepository<UserEntity,Long>{
  Optional<UserEntity> findByUsername(String u); boolean existsByUsername(String u); boolean existsByEmail(String e);
}
