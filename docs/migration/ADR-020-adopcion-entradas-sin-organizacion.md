# ADR-020 — Adopción de entradas del outbox sin organización

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

`OutboxRecorder.record` guarda
`organizationId = organizations.activeOrganizationId(actor.id)`. Si el
actor no tiene organización activa en ese momento, la entrada queda con
`organizationId = null` y el dispatcher — que solo envía entradas de la
organización verificada — nunca la procesa: queda PENDING para siempre.

## Decisión

1. **`outbox_entries.actorProfileId`** (Room v17): cada entrada registra
   el perfil local que la originó.
2. **Adopción en el dispatcher**: tras `requireSharedContext`, se ejecuta
   `outbox.adoptUnassigned(profileId, orgId)`, que asigna la organización
   verificada a las entradas con `organizationId IS NULL` cuyo
   `actorProfileId` sea ese perfil **o** sea NULL (entradas legadas
   anteriores a la columna: se adoptan para el primer perfil con sesión
   verificada, que es el caso documentado).
3. **Nunca reasignación**: entradas con `organizationId` distinta de NULL
   no se tocan; las de otro perfil (`actorProfileId` diferente) permanecen
   sin organización hasta que ese perfil verifique su organización.
4. **Auditoría**: la adopción registra `AuditEvent`
   (`Outbox`/`OUTBOX_ADOPT`) con el conteo.

## Alternativas descartadas

- **Reasignar todas las entradas sin org a la org verificada**: mezclaría
  comandos de perfiles distintos en un mismo tenant.
- **Resolver la org al enviar en lugar de adoptar**: ocultaría el problema
  y rompería el aislamiento por organización del outbox.

## Consecuencias

- Las entradas encoladas sin contexto se envían cuando su perfil verifica
  su organización; nada se envía a un tenant ajeno.
- En dispositivos compartidos, las entradas legadas (sin `actorProfileId`)
  las adopta el primer perfil que verifique organización; es un caso
  transitorio y documentado.
