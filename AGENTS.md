<!-- agent-rules-bootstrap:start -->
# Machine-Level Shared Agent Rules Bootstrap

Follow higher-priority system, platform, security, privacy, safety, and explicit
user instructions first.

Once per session, if it is not already in context, read and follow:

- `/Users/sanmahapong/.agent-rules/GLOBAL_RULES.md`

Do not re-read that file unless it changed on disk.

For non-trivial work, if they are not already in context:

1. Read `/Users/sanmahapong/.agent-rules/PLAYBOOKS.md`.
2. Load only the playbooks relevant to the request from:
   `/Users/sanmahapong/.agent-rules/playbooks/`.
3. Follow more-specific repository, directory, component, and task-level
   instructions when present.

Non-trivial work: no writes until spec and plan are approved.

When asked which rules are active, report only files actually read in the
current session.
<!-- agent-rules-bootstrap:end -->
