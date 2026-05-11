-- Defense in depth for databases migrated from earlier local iterations:
-- all application-managed audit timestamps should have DB defaults as well.

alter table spky_user_account
    alter column created_at set default now(),
    alter column updated_at set default now();

alter table spky_user_session
    alter column started_at set default now(),
    alter column created_at set default now();

alter table spky_investigation
    alter column created_at set default now(),
    alter column updated_at set default now();

alter table spky_investigation_run
    alter column created_at set default now();

alter table spky_chat_message
    alter column created_at set default now();

alter table spky_query_template
    alter column created_at set default now(),
    alter column updated_at set default now();

alter table spky_query_execution
    alter column created_at set default now();

alter table spky_timeline_event
    alter column created_at set default now();

alter table spky_service_node
    alter column created_at set default now();

alter table spky_service_edge
    alter column created_at set default now();

alter table spky_downstream_call
    alter column created_at set default now();

alter table spky_feedback
    alter column created_at set default now();

alter table spky_audit_event
    alter column created_at set default now();

alter table spky_llm_credential
    alter column updated_at set default now();
