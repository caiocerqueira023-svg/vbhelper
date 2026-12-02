# V-Pet — especificação de protocolo de escrita (DM20 copy send)

Status: **primeira implementação de escrita, nível de evidência “documentado em código
comunitário, não validado em hardware”**. Este documento registra a derivação exata do único
frame de escrita implementado hoje, para que qualquer alteração futura seja rastreável.

- Data: 25/11/2026
- Modelo habilitado: **Digital Monster Ver.20th (DM20)** — modo *copy send*
- Modelos **não** habilitados: DMX, Pendulum Ver.20th, Pendulum Z, Digital Monster Color,
  Pendulum Color (sem builder documentado; permanecem `Unsupported`)
- Implementação: `hardware-vpet/src/main/java/com/tamerslab/hardware/vpet/write/`
- Pesquisa de base: `analysis/vpet-rea/WRITE_RESEARCH.md`

> **Aviso.** O frame abaixo foi derivado de uma implementação comunitária de referência
> (DMComm-Python, licença MIT) e da sintaxe DigiROM documentada na pesquisa do utilizador. Ele
> **nunca foi observado num aparelho físico** por este projeto. A UI exige confirmação explícita
> “experimental” e o resultado máximo que a sessão reporta sozinha é `SentUnverified`; só uma
> leitura de volta pode produzir `CompletedVerified`/`VerificationMismatch`.

## 1. Cadeia de evidência

| # | Fonte | O que foi extraído | Confiança |
|---|---|---|---|
| E1 | Pesquisa local `digimon_acom_btcom_wificom_pesquisa.md` §18 (sintaxe DigiROM) | Prefixo de família (`V`=V-Pet 2 contatos), segundo caractere = turno (`1` envia primeiro, `2` responde primeiro), palavras de 16 bits em hex separadas por `-`, `@` = dígito de checksum calculado, `^` = máscara de cópia/inversão de bits recebidos | Alta (documentação do projeto + DMComm) |
| E2 | DMComm-Python `lib/dmcomm/protocol/digirom.py` (main, v0.9.1) | `ClassicCommandSegment.from_string` (gramática `@`/`^`), `ClassicDigiROM._pre_send` (cálculo do checksum acumulado mod 16 e posição do dígito) | Alta (código de referência) |
| E3 | DMComm-Python `lib/dmcomm/protocol/dm20.py` (main, v0.9.1) | Constantes `MODE_SINGLE=0`, `MODE_SEND=1`, `MODE_TAG=2`, `MODE_GET=3`, `ROSTER_SIZE=134`; layout de 10 palavras em `BattleOrCopy.__getitem__`; valores por omissão (`0x0101` para nome ausente, `0xE` markers) | Alta (código de referência) |
| E4 | Pesquisa local §20.5 | Confirma que o DM20 tem modos de *copy send*/*copy get* (`MODE_SEND`/`MODE_GET`) e campos (nome, versão, índice, atributo, sprites, poder, hit masks, checksum) | Média-alta |
| E5 | DMComm `codes.txt` | Exemplos de códigos clássicos testados (`V1-FC03-FD02` etc.) e a nota de **perspectiva invertida** (“I win” = brinquedo perde) | Alta para os códigos listados; **nenhum exemplo de copy** está listado |
| E6 | `wiki.humulos.com` (páginas DM20/Copymon citadas na pesquisa) | **Indisponível** (404 no momento da consulta) — não usada como evidência | — |
| E7 | [Humulos — DM20 DigiROMs](https://humulos.com/digimon/dm20/digirom/) (códigos reais “Copy Get” usados com NacaSerial para injetar copymon) | 10 códigos reais no mesmo formato de 10 palavras; w3 = turno+`MODE_SEND`+versão; w4 = **índice + atributo** (ex.: `03AE` = índice 14/Blitz Greymon, atributo 2/Virus); w5..w9 = `000E`; última palavra `@000E` (checksum target 0) | Alta (código publicado e usado pela comunidade); ainda assim não é uma captura nossa |

Consequência: a evidência é forte para a **sintaxe, o checksum e o layout do frame** (E7 confirma o
shape palavra a palavra, inclusive o atributo) e média para a **semântica do copy send** (turno,
menu do aparelho, se o brinquedo aceita o frame sozinho e onde guarda).


## 2. Sintaxe clássica (implementada em `ClassicDigiRomBuilder`)

```
V1-<w1>-<w2>-...-<wN>
```

- `V` = família de sinal V-Pet (2 contatos); `1` = este lado fala primeiro.
- Cada `w` é uma palavra de 16 bits em hex (4 dígitos, maiúsculas na serialização).
- Checksum (`@`): soma dos nibbles de **todas** as palavras enviadas, mod 16, acumulada entre
  segmentos; quando um segmento tem target, o nibble de checksum (offset 12 = nibble alto por
  omissão) é escolhido para que a soma alcance o target.
- `^` (máscara espelhada) existe na gramática mas **não é usada** pelo frame de copy; a
  implementação atual não a gera.

## 3. Frame DM20 *copy send* (o que é enviado)

Derivado de `BattleOrCopy(mode=MODE_SEND=1, turn=1)` com os campos não aplicáveis a copy
inativos. Índices 1-based como no código original:

| Palavra | Fórmula | Valor por omissão |
|---|---|---|
| w1 | nome do Tamer (2 primeiros caracteres), `0x0101` quando ausente | `0x0101` |
| w2 | nome do Tamer (2 últimos caracteres) | `0x0101` |
| w3 | `turn<<15 \| pattern<<10 \| mode<<8 \| version<<4 \| 0xE` | `0x8000 \| 0<<10 \| 1<<8 \| v<<4 \| 0xE` |
| w4 | `index<<6 \| attribute<<4 \| 0xE`; o atributo decodificado é enviado quando conhecido (0 se a leitura não trouxe) | `(i<<6)\|(a<<4)\|0xE` |
| w5 | sprites (inativos em copy) | `0x000E` |
| w6 | tag meter/poder (inativos em copy) | `0x000E` |
| w7 | índice/atributo traseiro (só TAG) | `0x000E` |
| w8 | sprites traseiros (só TAG) | `0x000E` |
| w9 | poder traseiro (só TAG) | `0x000E` |
| w10 | hit masks (inativos em copy) + **dígito de checksum target 0** no nibble alto | `f00E`, com `f` calculado |

### Exemplo canônico (teste fixo do projeto)

Perfil: `sourceIndex = 4` (Greymon na tabela DM20 usada pelo leitor), `sourceVersion = 3`.

```
V1-0101-0101-813E-010E-000E-000E-000E-000E-000E-F00E
```

Verificação do checksum (algoritmo E2): zera-se o nibble de checksum de `w10`, somam-se os
nibbles de **todas** as 10 palavras — incluindo os restantes nibbles de `w10` (`0x000E` = 14) —
e acumula-se mod 16:

- `w1..w9` = 2+2+26+15+14·5 = 115
- `w10` (sem o dígito) = 14 → soma = 129; `129 mod 16 = 1`
- dígito = `(0 - 1) mod 16 = 15 = 0xF` → `w10 = 0xF00E`
- soma final = 129 − 14 + (15+14) = 144 ≡ 0 (mod 16) ✔

(Nota de processo: uma primeira versão deste documento errou o cálculo por omitir os nibbles do
próprio `w10` e publicou `D00E`; o teste `Dm20CopyEncoderTest` fixa `F00E` e o teste de
propriedade verifica `soma ≡ 0`.)

### Confronto com códigos reais publicados (E7)

Exemplos reais de *Copy Get* do DM20 publicados pela Humulos (usados com NacaSerial para colocar
um copymon no aparelho, por exemplo para Jogress):

```
V1-0C02-1207-810E-03AE-000E-000E-000E-000E-000E-@000E   Blitz Greymon, versão A, tamer BLGR
V1-1203-0107-811E-07DE-000E-000E-000E-000E-000E-@000E   Cres Garurumon, versão B
V1-0501-0907-812E-0F8E-000E-000E-000E-000E-000E-@000E   Aegisdramon, versão C
```

O que eles confirmam e o que diferem do nosso frame:

| Campo | Publicado | Nosso encoder | Conclusão |
|---|---|---|---|
| w3 | `81?E` (turno 1, modo 1, versão no nibble) | idêntico | ✔ layout confirmado |
| w4 | `03AE` = índice 14 + atributo 2 | índice + atributo | ✔ atributo **é** enviado (o modelo `MODE_SEND` do DMComm zera-o; os códigos publicados mandam) |
| w5..w9 | `000E` | `000E` | ✔ |
| w10 | `@000E` (checksum target 0, dígito no nibble alto) | `f00E` calculado | ✔ equivalente (o executador calcula o `@`; nós enviamos já calculado) |
| w1/w2 | nome do Tamer original (4 caracteres, ex. `0C02-1207` = “BLGR”) | `0101-0101` = “AAAA” | ⚠️ funcionalmente plausível, mas o nome original não é preservado (ver §5) |

Esses códigos mostram também que o modo na palavra 3 é `1` (`MODE_SEND`) — ou seja, o frame
enviado por nós representa o **lado que envia a cópia**, e é o aparelho que faz o “copy get”.
Isso valida a escolha de `turn=1`/`MODE_SEND` (mas não dispensa o teste físico).


## 4. O que o código implementa hoje

| Peça | Comportamento |
|---|---|
| `ClassicDigiRomBuilder` | Serializa palavras + aplica o checksum acumulado (E2). Testado com códigos reais de `codes.txt` e com a propriedade de checksum. |
| `Dm20CopyEncoder` | Gera **um** DigiROM de copy send para DM20 com versão + índice + atributo; recusa índice `0` (espécie oculta) e `>133` (fora do roster 134), e versões fora de 0..15. Não lê nem reenvia `payloadHex`. |
| `DocumentedVpetCompatibilityChecker` | DM20→DM20 com identidade → `Experimental`; mesma família sem identidade válida → `Unsupported`; mesmo modelo de outra família → `Unsupported`; modelos diferentes → `RequiresConversion`. |
| `VpetWriteSession` | Só envia com `allowExperimental = true` (confirmação explícita); sequencia 1 comando por vez, timeout de 4 s, e termina em `SentUnverified` — nunca “verificado”. |
| `VpetProfileReadBackVerifier` | Compara a leitura de volta com o perfil esperado: modelo/version/index/name/stage/attribute/power verificáveis; índice 0/modele errado → `Inconclusive`. |
| UI (`VpetWritePanel`) | Lista parceiros importados com perfil, mostra o veredito, exige checkbox “experimental”, envia com o aparelho conectado e oferece “ler de volta para verificar”. |

O que **não** existe: envio para outros modelos; código de batalha/jogress/unlock; conversão de
campos entre modelos; gravação do “estado completo” do aparelho (isso não existe no protocolo
conhecido — ver `WRITE_RESEARCH.md` §2).

## 5. Desconhecidos que só hardware resolve

1. O aparelho precisa estar em **COPY → RECEIVE** (ou equivalente) e em que momento? A UI instrui
   o utilizador, mas o menu exato e o momento de iniciar a conexão não foram observados.
2. O aparelho aceita o frame e **guarda** a cópia? Onde (slot de copymon, substituição, etc.)?
   Os códigos publicados (E7) indicam que sim para “Copy Get”, mas não sabemos se o nosso frame
   completo (com o nome padrão) é aceito.
3. O campo `version` deve ser a versão lida (`0..4` para A..E, `6..9` no Pendulum)? Os códigos
   publicados usam 0..4; o leitor pode devolver 6..9 para DM20 em tabela Pen20 — o read-back
   denuncia divergência.
4. O índice do leitor (tabela `dm20`/`pen20` do `lector.js`) corresponde ao roster 134 do
   DMComm/Humulos? Se não, o Digimon enviado pode não ser o esperado — por isso o read-back
   compara `index`+`name`.
5. **Nome do Tamer (w1/w2)**: os códigos publicados levam o nome original (4 caracteres); nós
   enviamos o valor padrão do DMComm (`0101`/“AAAA”). Pode ser irrelevante para o aparelho ou
   pode aparecer no copymon; testar. Para preservar o nome original seria preciso lê-lo da
   resposta (não implementado).
6. Comportamento com aparelho que já tem Digimon: sobrescreve alguma coisa? (tratar como risco).
7. Timing: o A-Com executa o DigiROM; o espaçamento entre palavras é do firmware. O pacing de
   confirmação do app (450 ms por comando) é do transporte, não do protocolo.
8. O atributo enviado veio da leitura; se o aparelho validar atributo×índice, um valor divergente
   pode rejeitar a cópia (o read-back detecta).


## 6. Checklist de validação física (obrigatório antes de remover o aviso experimental)

1. Aparelho de **teste** (não o principal), versão identificada, Digimon substituível.
2. Abrir `COPY` no aparelho; selecionar a opção de recepção (equivalente a “Copy Receive”).
3. Conectar A-Com USB; importar antes uma leitura válida desse aparelho (para ter perfil).
4. Enviar o frame; registrar log sanitizado e qualquer mensagem do aparelho.
5. **Ler de volta** e comparar nome/índice/estágio/atributo; registrar
   `CompletedVerified`/`VerificationMismatch`/`Inconclusive`.
6. Repetir em DM20 com versão diferente; só depois considerar outro modelo (que exigirá novo
   builder documentado — nunca extrapolar deste frame).
7. Se a leitura de volta divergir: **não** ajustar o frame por tentativa e erro num aparelho com
   dados; registrar a captura e voltar para pesquisa.

## 7. Referências

- Pesquisa local (base do utilizador): `digimon_acom_btcom_wificom_pesquisa.md` §18, §20.5, §21–23
- [DMComm-Python `digirom.py`](https://github.com/dmcomm/dmcomm-python/blob/main/lib/dmcomm/protocol/digirom.py)
- [DMComm-Python `dm20.py`](https://github.com/dmcomm/dmcomm-python/blob/main/lib/dmcomm/protocol/dm20.py)
- [DMComm `codes.txt`](https://github.com/dmcomm/dmcomm-project/blob/main/codes.txt)
- [DMComm-Python CHANGELOG (v0.9.1)](https://github.com/dmcomm/dmcomm-python/blob/main/CHANGELOG.md)
- [Humulos — DM20 DigiROMs (códigos reais “Copy Get”)](https://humulos.com/digimon/dm20/digirom/)
- [0NL1NE](https://0nl1ne.net/) — conceito de DigiROM (não é dump/backup do aparelho)
