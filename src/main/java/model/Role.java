package model;

/**
 * STUDENT books appointments; MANAGER manages one service; DEPT_MANAGER manages every service of one
 * academic department; ADMIN manages everything; SUPPORT (help desk) answers the
 * students' help requests and can look up a student's file (read only, plus a few account actions).
 */
public enum Role { STUDENT, MANAGER, DEPT_MANAGER, ADMIN, SUPPORT }
