package model;

import java.time.LocalDateTime;

public record Request(int id, int studentId, String studentName,
                      int serviceId, String serviceName,
                      String subject, String message,
                      RequestStatus status, LocalDateTime createdAt,
                      String response) {}