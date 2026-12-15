package com.exoticfresh.notifications;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WhatsAppMessageRepository extends JpaRepository<WhatsAppMessageLog, Long> {
    List<WhatsAppMessageLog> findTop60ByOrderBySentAtDesc();
}
