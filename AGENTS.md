# Agent Guidelines

## Logging

- Prefer `LoggerFactory.getLogger(javaClass)` when initializing loggers in classes
  and objects, rather than explicitly naming the class with `::class.java`.
