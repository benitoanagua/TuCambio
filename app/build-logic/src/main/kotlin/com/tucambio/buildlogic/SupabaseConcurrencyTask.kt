package com.tucambio.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.Files

/**
 * Porta de `supabase/tests/assert_concurrency.sh` a Gradle (ADR-042):
 * tres carreras PostgreSQL reales (decisión de movimiento, revisión de
 * evidencia, idempotencia) verificando que exactamente un comando gana
 * y el resto se rechaza. Requiere `DATABASE_URL`.
 */
@DisableCachingByDefault(because = "Test de concurrencia contra PostgreSQL externo")
abstract class SupabaseConcurrencyTask : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testsDir: DirectoryProperty

    init {
        group = "verification"
        description = "Carreras de concurrencia PostgreSQL (movimiento, evidencia, idempotencia)"
    }

    private lateinit var mode: PsqlBridge.Mode.Url
    private lateinit var tmp: File

    @TaskAction
    fun run() {
        val url = System.getenv("DATABASE_URL")?.takeIf { it.isNotBlank() }
            ?: throw org.gradle.api.GradleException("DATABASE_URL es requerido")
        mode = PsqlBridge.Mode.Url(url)
        tmp = Files.createTempDirectory("m184-concurrency").toFile()
        try {
            check(PsqlBridge.runFile(mode, null,
                File(testsDir.get().asFile, "assert_concurrency_setup.sql")) == 0) {
                "Fixtures de concurrencia fallaron"
            }
            check(PsqlBridge.runSql(mode, null, TRANSITION_TO_REVIEW) == 0) {
                "Transición inicial a EN_VERIFICATION falló"
            }

            raceMovement()
            raceEvidence()
            raceIdempotency()
            logger.lifecycle("M1.8.4 PostgreSQL concurrency assertions passed")
        } finally {
            tmp.deleteRecursively()
        }
    }

    // ── Infraestructura de la carrera ─────────────────────────────────

    private fun waitUntil(sql: String, expected: String) {
        repeat(100) {
            if (PsqlBridge.query(mode, null, sql) == expected) return
            Thread.sleep(50)
        }
        throw org.gradle.api.GradleException(
            "Timeout esperando barrera de concurrencia: $sql",
        )
    }

    private var holder: Process? = null

    private fun startHolder(app: String, sql: String) {
        holder = PsqlBridge.startBackground(mode, null, sql, app,
            File(tmp, "$app.log"))
        waitUntil(
            "select count(*) from pg_stat_activity where application_name = '$app' " +
                "and wait_event = 'PgSleep'", "1",
        )
    }

    private fun waitTwoLockWaiters(a: String, b: String) {
        waitUntil(
            "select count(*) from pg_stat_activity where application_name in ('$a', '$b') " +
                "and wait_event_type = 'Lock'", "2",
        )
    }

    private fun finishHolder() {
        holder?.waitFor()
        holder = null
    }

    /** Lanza dos comandos que compiten; exige exactamente un exit 0. */
    private fun runRace(
        label: String, holderSql: String,
        appA: String, sqlA: String,
        appB: String, sqlB: String,
        verifySql: String,
    ) {
        startHolder("${label}-holder", holderSql)
        val logA = File(tmp, "$appA.log")
        val logB = File(tmp, "$appB.log")
        val pa = PsqlBridge.startBackground(mode, null, sqlA, appA, logA)
        val pb = PsqlBridge.startBackground(mode, null, sqlB, appB, logB)
        waitTwoLockWaiters(appA, appB)
        finishHolder()
        val sa = pa.waitFor()
        val sb = pb.waitFor()
        val oneWinner = (sa == 0) != (sb == 0)
        if (!oneWinner) {
            throw org.gradle.api.GradleException(
                "$label: se esperaban un éxito y un rechazo.\n" +
                    "A($sa): ${logA.readText()}\nB($sb): ${logB.readText()}",
            )
        }
        check(PsqlBridge.runSql(mode, null, verifySql) == 0) {
            "$label: verificación post-carrera falló"
        }
        logger.lifecycle("$label: one winner, one rejected stale transition")
    }

    // ── Carreras ──────────────────────────────────────────────────────

    private fun raceMovement() {
        runRace(
            label = "movement race",
            holderSql = """
                begin;
                select id from public.external_movements
                 where id = '95000000-0000-0000-0000-000000000001' for update;
                select pg_sleep(2);
                commit;
            """.trimIndent(),
            appA = "m184-movement-a",
            sqlA = """set role tucambio_backend; select public.command_transition_external_movement(
                '91000000-0000-0000-0000-000000000001','92000000-0000-0000-0000-000000000001',
                '95000000-0000-0000-0000-000000000001','CONFIRMED','movement-race-a',decode(repeat('02',32),'hex'));""",
            appB = "m184-movement-b",
            sqlB = """set role tucambio_backend; select public.command_transition_external_movement(
                '91000000-0000-0000-0000-000000000002','92000000-0000-0000-0000-000000000001',
                '95000000-0000-0000-0000-000000000001','NOT_CONFIRMED','movement-race-b',decode(repeat('03',32),'hex'));""",
            verifySql = """
                do ${'$'}${'$'}
                begin
                  if (select status from public.external_movements
                      where id = '95000000-0000-0000-0000-000000000001')
                     not in ('CONFIRMED', 'NOT_CONFIRMED') then
                    raise exception 'Movement did not reach exactly one final decision';
                  end if;
                  if (select count(*) from public.financial_domain_events
                      where entity_id = '95000000-0000-0000-0000-000000000001'
                        and event_type in ('MOVEMENT_CONFIRMED', 'MOVEMENT_NOT_CONFIRMED')) <> 1 then
                    raise exception 'Movement race must append exactly one final decision event';
                  end if;
                end;
                ${'$'}${'$'};
            """.trimIndent(),
        )
    }

    private fun raceEvidence() {
        runRace(
            label = "evidence race",
            holderSql = """
                begin;
                select id from public.tenant_evidence
                 where id = '96000000-0000-0000-0000-000000000001' for update;
                select pg_sleep(2);
                commit;
            """.trimIndent(),
            appA = "m184-evidence-a",
            sqlA = """set role tucambio_backend; select public.command_review_tenant_evidence(
                '91000000-0000-0000-0000-000000000001','92000000-0000-0000-0000-000000000001',
                '96000000-0000-0000-0000-000000000001','EN_REVISION',null,'evidence-race-a',decode(repeat('04',32),'hex'));""",
            appB = "m184-evidence-b",
            sqlB = """set role tucambio_backend; select public.command_review_tenant_evidence(
                '91000000-0000-0000-0000-000000000002','92000000-0000-0000-0000-000000000001',
                '96000000-0000-0000-0000-000000000001','EN_REVISION',null,'evidence-race-b',decode(repeat('05',32),'hex'));""",
            verifySql = """
                do ${'$'}${'$'}
                begin
                  if (select review_status from public.tenant_evidence
                      where id = '96000000-0000-0000-0000-000000000001') <> 'EN_REVISION' then
                    raise exception 'Evidence race did not persist EN_REVISION';
                  end if;
                  if (select count(*) from public.evidence_review_events
                      where evidence_id = '96000000-0000-0000-0000-000000000001'
                        and to_status = 'EN_REVISION') <> 1 then
                    raise exception 'Evidence race must append exactly one review event';
                  end if;
                end;
                ${'$'}${'$'};
            """.trimIndent(),
        )
    }

    private fun raceIdempotency() {
        val lockKey =
            "92000000-0000-0000-0000-000000000001:91000000-0000-0000-0000-000000000001:" +
                "REVIEW_TENANT_EVIDENCE:evidence-idem-race"
        startHolder("m184-idem-holder", """
            select pg_advisory_lock(hashtextextended('$lockKey', 0));
            select pg_sleep(2);
            select pg_advisory_unlock(hashtextextended('$lockKey', 0));
        """.trimIndent())

        val idemSql = """set role tucambio_backend; select public.command_review_tenant_evidence(
            '91000000-0000-0000-0000-000000000001','92000000-0000-0000-0000-000000000001',
            '96000000-0000-0000-0000-000000000002','EN_REVISION',null,'evidence-idem-race',decode(repeat('06',32),'hex'));"""
        val logA = File(tmp, "m184-idem-a.log")
        val logB = File(tmp, "m184-idem-b.log")
        val pa = PsqlBridge.startBackground(mode, null, idemSql, "m184-idem-a", logA)
        val pb = PsqlBridge.startBackground(mode, null, idemSql, "m184-idem-b", logB)
        waitTwoLockWaiters("m184-idem-a", "m184-idem-b")
        finishHolder()
        pa.waitFor(); pb.waitFor()

        val combined = logA.readText() + logB.readText()
        val originals = Regex("\"replayed\": false").findAll(combined).count()
        val replays = Regex("\"replayed\": true").findAll(combined).count()
        if (originals != 1 || replays != 1) {
            throw org.gradle.api.GradleException(
                "La carrera idempotente no devolvió un original y un replay " +
                    "(original=$originals replay=$replays).\n$combined",
            )
        }
        check(PsqlBridge.runSql(mode, null, IDEMPOTENCY_VERIFY) == 0) {
            "verificación de idempotencia falló"
        }
        logger.lifecycle("idempotency race: one original result, one replay, one audit event")
    }

    // ── SQL de las carreras ───────────────────────────────────────────

    private val TRANSITION_TO_REVIEW = """
        set role tucambio_backend;
        select public.command_transition_external_movement(
          '91000000-0000-0000-0000-000000000001',
          '92000000-0000-0000-0000-000000000001',
          '95000000-0000-0000-0000-000000000001',
          'IN_VERIFICATION', 'concurrency-start',
          decode(repeat('01', 32), 'hex')
        );
    """.trimIndent()

    private val IDEMPOTENCY_VERIFY = """
        do ${'$'}${'$'}
        begin
          if (select count(*) from public.evidence_review_events
              where evidence_id = '96000000-0000-0000-0000-000000000002') <> 1 then
            raise exception 'Idempotent race must not duplicate review events';
          end if;
          if (select count(*) from public.financial_command_idempotency
              where tenant_id = '92000000-0000-0000-0000-000000000001'
                and actor_user_id = '91000000-0000-0000-0000-000000000001'
                and command_type = 'REVIEW_TENANT_EVIDENCE'
                and idempotency_key = 'evidence-idem-race') <> 1 then
            raise exception 'Idempotent race must persist exactly one command result';
          end if;
        end;
        ${'$'}${'$'};
    """.trimIndent()
}
