<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=true; section>
  <#if section = "header">
    Código por correo
  <#elseif section = "form">
    <p>Enviaremos el código a <strong>${maskedEmail}</strong>.</p>
    <p>Usa el último código recibido. Vence en 5 minutos.</p>
    <form id="sgejd-email-code" action="${url.loginAction}" method="post">
      <#if codeSent>
        <div class="${properties.kcFormGroupClass!}">
          <label for="emailCode" class="${properties.kcLabelClass!}">Código de 6 dígitos</label>
          <input id="emailCode" name="emailCode" type="text" class="${properties.kcInputClass!}"
                 inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" maxlength="6" autofocus />
        </div>
        <button class="${properties.kcButtonClass!} ${properties.kcButtonPrimaryClass!} ${properties.kcButtonBlockClass!} ${properties.kcButtonLargeClass!}"
                type="submit" name="operation" value="verify">Verificar y entrar</button>
        <p>¿No llegó? Revisa la carpeta de spam. Puedes pedir otro después de un minuto.</p>
      </#if>
      <button class="${properties.kcButtonClass!} ${properties.kcButtonDefaultClass!} ${properties.kcButtonBlockClass!}"
              type="submit" name="operation" value="send" formnovalidate>
        <#if codeSent>Enviar otro código<#else>Enviar código a mi correo</#if>
      </button>
    </form>
  </#if>
</@layout.registrationLayout>
