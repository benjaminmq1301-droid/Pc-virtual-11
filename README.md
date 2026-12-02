# Virtual PC 11 — estado honesto do projeto

Aplicativo Android nativo (Kotlin) para gerenciar configuração privada de VMs e conectar um framebuffer VNC a um processo **QEMU system emulation real**. A interface não desenha nem simula um desktop Windows.

## Limitação crítica: ainda não é um produto funcional para Windows 11

Este repositório contém o aplicativo/integração, **mas não contém o executável QEMU ARM64 para Android, firmware UEFI, TPM 2.0/swtpm ou imagem do Windows**. Portanto, a VM não inicia até que dependências compatíveis sejam fornecidas; o botão Iniciar reporta o erro do executável ausente. Sem firmware UEFI e TPM, não se deve declarar suporte ao instalador/requisitos do Windows 11. O projeto está deliberadamente marcado como incompleto, conforme o requisito de não fingir uma execução testada.

O launcher configura QEMU com TCG (tradução/emulação de CPU x86_64 em software), disco RAW persistente, serial e display VNC local. **TCG não é virtualização x86 acelerada** e pode ser extremamente lento. Esta configuração inicial não configura UEFI/TPM; por isso não atende ainda ao boot validado de Windows 11 x64.

O arquivo esperado é `app/src/main/jniLibs/arm64-v8a/libqemu-system-x86_64.so`: um executável QEMU PIE/ARM64 para Android, com dependências dinâmicas compatíveis e suporte `x86_64-softmmu` + TCG. Não baixe executáveis aleatórios nem renomeie uma biblioteca compartilhada. Esse artefato precisa ser construído e validado a partir de fonte e toolchain compatíveis. O projeto não inventa um artefato ou uma API de virtualização Android.

## Implementado no repositório

- Interface Android nativa e gerenciador de VMs.
- Configuração RAM/disco, metadata JSON e disco RAW persistente no diretório privado do app.
- Importação de ISO via seletor Android e cópia para a pasta privada da VM.
- Launcher de processo QEMU real: falha claramente se o executável não estiver instalado; não reporta sucesso fictício.
- Viewer RFB/VNC básico local (framebuffer raw) e entrada de ponteiro/teclas comuns.
- Botões criar/iniciar/desligar/importar ISO/excluir possuem ações, com remoção explícita dos dados ao excluir.

## Dependências documentadas

- QEMU upstream: https://www.qemu.org/docs/master/about/emulation.html — system emulation usa emulação de CPU quando TCG está habilitado; desempenho não equivale a KVM.
- QEMU host/target documentation: https://wiki.qemu.org/Documentation/Platforms — a disponibilidade do host/build varia; esta configuração Android não afirma ser um build oficial suportado.
- Android AVF: https://source.android.com/docs/core/virtualization — framework do sistema baseado em virtualização/hypervisor suportado pelo dispositivo; não é uma API genérica usada por este app para executar guest Windows x86_64 em ARM64.
- Android Storage Access Framework: https://developer.android.com/guide/topics/providers/document-provider — usado para o usuário escolher a ISO; o app copia o arquivo ao armazenamento privado.

## Abrir e compilar

1. Abra este diretório no Android Studio atual, com JDK 17 e Android SDK Platform 35 instalados.
2. Aguarde a sincronização Gradle (requer acesso às versões do Android Gradle Plugin/Kotlin declaradas nos scripts).
3. Compile a aplicação: `./gradlew assembleDebug` se houver Gradle Wrapper local, ou `gradle assembleDebug` com Gradle 8.9 instalado. O repositório ainda não inclui `gradlew`/wrapper JAR.
4. APK esperado: `app/build/outputs/apk/debug/app-debug.apk`.
5. A compilação gera apenas o APK aplicativo; não gera o executável QEMU nem torna Windows 11 inicializável.

## Validação executada

Nenhuma compilação Gradle, instalação em dispositivo Android, execução QEMU, boot Windows, TPM/UEFI ou sessão VNC foi executada neste ambiente. O repositório remoto foi verificado e os arquivos do projeto foram adicionados; isso não substitui testes. Não considere o produto concluído até integrar binários reproduzíveis e autorizados do motor/firmware/TPM, implementar configuração UEFI + TPM 2.0, executar testes em dispositivo ARM64 e validar o boot real com mídia/licença fornecida pelo usuário.

Não há ISO de Windows, firmware, licença ou binário compilado incluído.
