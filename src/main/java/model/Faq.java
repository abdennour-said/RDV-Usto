package model;

import java.time.LocalDateTime;

/** One frequently asked question of a service, with its answer. */
public record Faq(int id, int serviceId, String serviceName, String question, String answer,
                  int position, boolean published, LocalDateTime updatedAt) {}
