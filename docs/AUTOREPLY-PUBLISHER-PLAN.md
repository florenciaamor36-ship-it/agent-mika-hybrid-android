# Autoresponder y autopublicador: alcance y validación

## Alcance pedido

La meta de esta rama es recuperar la experiencia del autoresponder original de Daniel mediante Accesibilidad para las apps compatibles y agregar un autopublicador. No limitarlo a WhatsApp. `main` debe permanecer intacta hasta revisión y aprobación.

## Primer incremento en esta rama

- Reglas de respuestas escritas por la persona, asociadas al paquete exacto de una app.
- Acceso general y cada regla apagados de forma predeterminada; la app también debe estar habilitada en la lista de notificaciones.
- Este incremento contesta solo cuando Android ofrece una acción directa de respuesta `RemoteInput` en la notificación. No abre apps, no fabrica respuestas con IA, no toca controles de pantalla y no reintenta envíos dudosos.
- Limita las respuestas repetidas de una misma notificación y el volumen global. Apps financieras bloqueadas por la política existente.

Esto es una base funcional acotada, no la implementación completa de la meta.

## Trabajo que falta para completar el objetivo

1. Completar reglas generales de Accesibilidad para apps seleccionadas que no ofrecen respuesta rápida en notificaciones: detección de actividad/ventana, lectura de mensajes entrantes, selector de conversación y respuesta al campo correcto. Debe operar solo con paquetes elegidos, ofrecer controles de pausa/exclusión, evitar responder mensajes propios y registrar estado sin guardar contenido innecesario.
2. Crear el autopublicador: cola local persistente de borradores con texto y adjuntos, selección explícita de app/cuenta, horario, zona horaria, vista previa, cancelación, detección de éxito y control de duplicados. Solo publicar contenido que la persona haya preparado y programado; nunca reutilizar mensajes o publicar en una cuenta no seleccionada.
3. Para apps incompatibles o pantallas no reconocibles, pausar y pedir intervención; no adivinar botones ni volver a enviar ante un resultado incierto.
4. Añadir pruebas deterministas para reglas, límites, eventos duplicados, pantallas cambiantes y estados de publicación. Ejecutar CI y luego validar en el teléfono real autorizado. La compilación sola no demuestra compatibilidad con apps externas.

## Contrato inicial de respuesta por pantalla

Se añadió `AccessibilityReplyRule`, con almacenamiento local separado y apagado por defecto. La política solo produce un plan si coincide el paquete exacto, hay una palabra clave no vacía, se identifican de forma única el nodo de mensaje entrante, el campo editable y el botón de envío, y el texto no parece un código/aviso financiero. Si falta un identificador de vista o hay más de un candidato, no actúa. Incluye pruebas unitarias para esas condiciones.

Esto aún no conecta eventos del servicio de Accesibilidad con la ejecución real ni tiene una interfaz para configurar los IDs específicos de cada app; no es una función disponible para usar todavía. Se deja documentado para que no se confunda una política probada con respuesta automática ya integrada.

## Contrato inicial de autopublicación


La rama incluye `PublishPlan`, un modelo puro probado para el ciclo borrador → programado → publicación/aprobación/revisión → publicado o fallido. Verifica un paquete objetivo exacto, requiere consentimiento explícito por publicación, exige la app objetivo en primer plano en este primer contrato y no reintenta resultados inciertos. Esto todavía no está conectado a persistencia, interfaz, WorkManager ni al servicio de Accesibilidad: esos son los siguientes pasos, no se presenta como autopublicador operativo.

## Criterios para darlo por listo

- Las automatizaciones permanecen apagadas hasta que la persona las active; seleccionar apps es independiente de habilitar respuestas/publicación.
- Cada regla de respuesta y cada publicación tiene su propia app objetivo exacta. La persona puede pausar, editar y borrar reglas o publicaciones.
- No automatizar bancos, billeteras, pagos, contraseñas ni códigos de verificación.
- Validar que una notificación se responda como máximo una vez y que una publicación no se duplique tras reinicio, reconexión o error ambiguo.
- Probar builds y comportamiento en un teléfono físico; no afirmar compatibilidad con todas las apps sin una matriz de pruebas por app/versión.
