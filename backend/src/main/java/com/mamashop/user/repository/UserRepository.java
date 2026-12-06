package com.mamashop.user.repository;

import com.mamashop.user.entity.Role;
import com.mamashop.user.entity.User;
import java.util.List;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    /** email 一律先轉小寫再查（見 AuthService.normalizeEmail） */
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** 後台管理員列表 */
    List<User> findByRoleOrderByIdAsc(Role role);

    Optional<User> findByIdAndRole(Long id, Role role);

    /**
     * 下單時鎖住這位會員（SELECT ... FOR UPDATE），同一位會員的下單一個一個來。
     * 用途：檢查「未處理訂單數」和「建立訂單」之間不會被同一個人的另一筆下單插隊（見 OrderService.createOrder）。
     * 不同會員鎖的是不同列，互不影響。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
}
