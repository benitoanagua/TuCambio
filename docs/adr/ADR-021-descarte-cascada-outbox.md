# ADR-021 — Descarte en cascada de comandos del outbox y restauración

**Estado:** Aceptada provisionalmente, pendiente de ratificación.

## Contexto

El descarte manual (ADR-018) solo aceptaba entradas FAILED y no tenía
efecto sobre los hijos que dependían de ella: un padre DISCARDED dejaba a
sus hijos BLOCKED para siempre, y la UI ni siquiera permitía descartar
BLOCKED.

## Decisión

1. **Padre DISCARDED = dependencia irresoluble**: el dispatcher nunca
   envía un hijo cuya dependencia apunta a una entrada DISCARDED (queda
   BLOCKED con `lastError = "dependencia descartada: <clave>"`).
2. **Descarte en cascada** (`SyncUseCases.discardEntry`): acepta FAILED y
   BLOCKED, exige motivo y audita. Marca DISCARDED la entrada y, de forma
   transitiva, todos los comandos que dependen de ella (`dependsOnKeys`),
   con `lastError = "descartada por cascada: <claveDelPadre>"` y la nueva
   columna `discardedByCascadeOf` = clave de la raíz del descarte
   (Room v17). Los hijos ya SENT no se tocan: el servidor ya los recibió
   y no se puede "desenviar". Nunca se borran entradas ni cambios locales.
3. **Restauración** (`SyncUseCases.restoreEntry`, auditada `SYNC_RESTORE`,
   con motivo): DISCARDED → PENDING con `attempts = 0` y limpia
   `discardedByCascadeOf`. Si la entrada fue descartada en cascada de un
   padre que sigue DISCARDED, se rechaza con mensaje claro (hay que
   restaurar la raíz primero). Al restaurar una entrada también se
   restauran los hijos marcados con su clave en `discardedByCascadeOf`.
4. **UI**: el diálogo de descarte muestra cuántos dependientes se
   descartarían en cascada; las entradas DISCARDED muestran "Restaurar";
   BLOCKED muestra "Descartar".

## Alternativas descartadas

- **Descartar solo la entrada elegida**: dejaba hijos BLOCKED eternos.
- **Borrado físico**: viola la trazabilidad del outbox y del cambio local.
- **Cascada también sobre SENT**: no puede "desenviar" lo ya entregado;
  se documenta como limitación.

## Consecuencias

- El descarte es seguro y reversible; nada se pierde ni se envía a medias.
- La raíz del descarte queda identificable (`discardedByCascadeOf`) para
  la restauración y la auditoría.
