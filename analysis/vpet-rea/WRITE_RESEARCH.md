# V-Pet — pesquisa de escrita/transferência reversa (P4)

Pesquisa **aberta** e registro de evidências para a futura transferência Tamers Lab → V-Pet.
Este documento substitui qualquer suposição anterior: até a data abaixo **nenhum comando de
escrita foi recuperado, implementado ou validado** para os seis modelos lidos pelo módulo
`hardware-vpet`.

- Documento criado em: 25/11/2026
- Escopo: DM20, DMX, Pendulum Ver.20th, Pendulum Z, Digital Monster Color (DMC), Pendulum Color (PenC)
- Base de leitura existente: `analysis/vpet-rea/README.md` (REA do DBT-Link v18.9, `lector.js`)
- Pesquisa de ecossistema consultada: DMComm, A-COM, BTCom, WiFiCom/M5WiFiCom, A-COM Core2

> **Regra de segurança técnica.** Nenhum exemplo de DigiROM, checksum, operação ou comando de
> qualquer documento deve ser enviado a um V-Pet real até que modelo, operação, firmware do
> adaptador e significado dos campos estejam confirmados por evidência reproduzível. Um payload
> lido **não** é um comando de escrita e não pode ser reenviado como se fosse.

## 1. Estado atual do código

| Camada | Estado |
|---|---|
| Leitura (`VpetReadSession`, `VpetDecoders`) | Implementada e testada com vetores; hardware ainda não validado |
| Integridade da leitura (P0) | Leitura incompleta/inválida não finaliza mais e não gera parceiro |
| Procedência persistida (P1) | Perfil por indivíduo (`vpet_profile`) gravado na mesma transação do parceiro |
| Escrita (`VpetWriteEncoder`) | **DM20 copy-send implementado como experimental** (ver [WRITE_PROTOCOL_SPEC.md](WRITE_PROTOCOL_SPEC.md)); demais modelos sem implementação |
| Portão de compatibilidade (`VpetCompatibilityChecker`) | `DocumentedVpetCompatibilityChecker`: DM20→DM20 = `Experimental`; mesmo modelo de outra família = `Unsupported`; modelos diferentes = `RequiresConversion` |
| Sessão de escrita (`VpetWriteSession`) | Sequencia comandos de um encoder injetado, exige confirmação explícita para `Experimental`, nunca presume sucesso |
| Verificação (`VpetReadBackVerifier`) | `VpetProfileReadBackVerifier`: `CompletedVerified` só com leitura de volta compatível |
| UI de escrita | `VpetWritePanel`: lista parceiros importados, aviso experimental, checkbox de confirmação, envio e “ler de volta para verificar” |

Consequência direta: com o código atual, só o DM20 tem caminho de envio — e apenas com confirmação
explícita do utilizador, com aviso de que o frame nunca foi validado num aparelho físico. Os outros
modelos continuam a terminar em `Unsupported`.


## 2. O que ainda não sabemos (perguntas obrigatórias por modelo)

Responder **por modelo**, com evidência separada. Não extrapolar de DM20 para DMX/Pen20/PenZ;
não extrapolar de Color para 16 bits.

1. O aparelho aceita receber dados de outro V-Pet nesse modelo, e em qual modo/menu?
2. Qual é a sequência exata de comunicação de escrita (quem fala primeiro, pausas, turnos)?
3. Quais pacotes/blocos são enviados e quais validações o aparelho faz?
4. Existe confirmação explícita do aparelho? Como distingui-la de silêncio?
5. O aparelho altera algum dado local durante a operação (slots, itens, contadores)?
6. Há limites de versão, índice, espécie, estágio, atributo ou de estado (ovo, morto, hospital)?
7. É possível verificar o resultado com uma leitura posterior?
8. A operação funciona com o adaptador atual (A-Com USB / BTCom BLE / SPP) e em qual firmware?

## 3. Matriz de pesquisa (preencher somente com evidência)

| Modelo | Família de protocolo (leitura) | Escrita pesquisada | Evidência disponível | Bloqueio |
|---|---|---|---|---|
| DM20 | V clássico (2 contatos), 10 pacotes | **Sim — copy send (experimental)** | DMComm `dm20.py` (`BattleOrCopy`, `MODE_SEND`) + `digirom.py`; frame e checksum em [WRITE_PROTOCOL_SPEC.md](WRITE_PROTOCOL_SPEC.md) | Falta validação física + read-back num aparelho de teste |
| DMX | X (3 contatos/timing próprio) | **Não** | Apenas decodificação de leitura (`lector.js`) | Falta builder documentado por modelo |
| Pen20 | V/X com versões 6..9 | **Não** | Idem | Idem |
| PenZ | X com versões 6..11 | **Não** | Idem | Idem |
| DMC | `C1-` bloco de 16 bytes | **Não** | `lector.js` (leitura/`C1`); ecossistema descreve códigos Color | Falta protocolo de envio validado |
| PenC | `C2-` bloco de 16 bytes | **Não** | Idem; documentação comunitária tem divergências internas sobre o significado de `0010`/`0014` | Falta confirmação de operação |

Nenhuma coluna “gravável” pode ser marcada sem: (a) fonte identificável, (b) vetor reproduzível,
(c) teste em aparelho de teste, (d) leitura de volta comparada.

## 4. Comparação de campos (origem → destino)

Preencher só depois de responder §2. Campos “por modelo” não são conversíveis automaticamente.

| Campo | Lido na origem? | Gravável no destino? | Conversão necessária |
|---|---|---|---|
| Espécie/índice | Sim (exceto quando o aparelho esconde: índice 0) | Desconhecido | Tabela por modelo |
| Versão | Sim | Desconhecido | Regras por modelo/versão |
| Estágio | Parcial (DMX/PenZ/DMC/PenC) | Desconhecido | Confirmar codificação |
| Atributo | Parcial | Desconhecido | Confirmar enumeração e bits |
| Poder | Parcial | Desconhecido | Confirmar escala/limite |
| Payload bruto | Sim (resposta lida) | **Não é comando** | Não copiar cegamente |

## 5. Fontes a consultar (e ressalvas)

| Fonte | Uso | Ressalva |
|---|---|---|
| [DMComm — documentação](https://dmcomm.github.io/) e [guia Nano](https://dmcomm.github.io/guide/nano/) | Base dos protocolos clássicos, temporização, circuitos A-Com | Implementação comunitária, não especificação oficial |
| [dmcomm-python](https://github.com/dmcomm/dmcomm-python) (`digirom.py`, `dm20.py`, `dmog.py`, `auto.py`) | Parser de famílias DigiROM, campos por modelo, respondedor automático | Serve de referência; suporte varia por versão |
| [DigiMeta/Humulos — formatos](https://wiki.humulos.com/wiki/0NL1NE) | Campos inferidos por geração (DMOG, PenOG, Pen20, DMX/PenZ) | Engenharia reversa comunitária; páginas instáveis |
| [0NL1NE](https://0nl1ne.net/) | Explica o conceito de DigiROM (não é ROM/save) | Material descritivo |
| [WiFiCom](https://docs.wificom.dev/) / [wificom-lib](https://github.com/mechawrench/wificom-lib) | Execução de DigiROMs, Punchbag, turnos, batalhas online | Transporte ≠ protocolo do brinquedo |
| [M5WiFiCom](https://github.com/SuwitNaynan/m5wificom-source) | Separação `logic_acom` / `logic_btcom` / `logic_wificom` / `logic_digirom` | Firmware específico de M5Stack |
| [A-COM Core2](https://github.com/ultramcu/acom-digimon) | `docs/protocol.md`, banco `digirom_db.json` (com `UNTESTED`/`[NEEDS DMC]`) | Divergência interna sobre `0010`/`0014`; fonte independente |
| [Humulos — DigiROM tools](https://humulos.com/digimon/digirom/) | Códigos por linha de V-Pet | Códigos de batalha/transferência comunitários |

## 6. Arquitetura já preparada no código

```
VpetProfile (app, Room)                    ← procedência persistida (P1)
        │  mapa para tipo de protocolo
        ▼
VpetTransferProfile (hardware-vpet/write)  ← visão sem Room
        │
        ▼
VpetCompatibilityChecker                   ← portão: hoje tudo Unsupported
        │ Supported (só com pesquisa)
        ▼
VpetWriteEncoder                           ← a criar por modelo, com vetores
        │ comandos ordenados
        ▼
VpetWriteSession                           ← sequência + timeout + confirmação do transporte
        │
        ▼
VpetLink (USB / BLE / SPP)                 ← já existe para leitura
        │
        ▼
VpetReadBackVerifier → VpetWriteVerification → VpetWriteResult
```

Estados de resultado (não usar “concluído” sem leitura de volta):

- `CompletedVerified` — leitura de volta confirmou os campos verificáveis;
- `SentUnverified` — transporte aceitou todos os comandos, aparelho **não** confirmado;
- `Failed` — erro de transporte/protocolo ou falta de confirmação;
- `Unsupported` — sem protocolo/conversão validada para o par origem→destino;
- `VerificationMismatch` — houve leitura e os dados diferem do esperado.

## 7. Ordem recomendada (não inverter)

1. Estabilizar leitura e persistência (feito nesta rodada).
2. Escolher **um** modelo com aparelho de teste disponível (sugestão: DM20, se for o primeiro).
3. Capturar comunicações com adaptador conhecido e firmware identificado; registrar modelo,
   versão, modo do menu, botão pressionado e log sanitizado.
4. Escrever a especificação do modelo em §2/§3 com as evidências.
5. Implementar `VpetWriteEncoder` daquele modelo + testes com vetores capturados.
6. Só então habilitar o `VpetCompatibilityChecker` para aquele par e testar em aparelho de teste
   com um Digimon descartável.
7. Rodar leitura de volta e classificar; só marcar `CompletedVerified` se os campos conferirem.
8. Expandir para outro modelo apenas depois de o primeiro estar comprovado.

## 8. Riscos conhecidos

- **Sobrescrita/perda** de um Digimon existente no aparelho de destino: usar aparelho de teste.
- **Clones**: payloads lidos podem gerar cópias; a política atual é um indivíduo novo por leitura
  (sem deduplicação), decisão existente que não muda silenciosamente.
- **Checksum ≠ autenticação**: os formatos conhecidos usam somas/XOR/campos espelhados; não há
  evidência de criptografia. Não descrever checksum como proteção contra falsificação.
- **Perspectiva do código**: em bases comunitárias, “eu ganho” pode significar que o brinquedo
  perde. Registrar de qual lado o texto descreve a ação.
- **Adaptador ≠ protocolo**: aceitar um DigiROM de leitura não prova capacidade de escrita.
