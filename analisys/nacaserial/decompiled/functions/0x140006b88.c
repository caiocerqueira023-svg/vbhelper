// rea decompile_all
// name: serialib::readString
// address: 0x140006b88
// body: available
// range: 0x140006b88-0x140006ca6 inclusive
// non_contiguous: false
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* serialib::readString(char*, char, unsigned int, unsigned int) */

ulonglong __thiscall
serialib::readString(serialib *this,char *param_1,char param_2,uint param_3,uint param_4)

{
  int iVar1;
  uint uVar2;
  ulonglong uVar3;
  timeOut local_1c [11];
  char local_11;
  uint local_10;
  uint local_c;
  
  if (param_4 == 0) {
    uVar3 = readStringNoTimeOut(this,param_1,param_2,param_3);
  }
  else {
    local_c = 0;
    timeOut::timeOut(local_1c);
    timeOut::initTimer(local_1c);
    do {
      if (param_3 <= local_c) {
        return 0xfffffffd;
      }
      iVar1 = timeOut::elapsedTime_ms(local_1c);
      local_10 = param_4 - iVar1;
      if (0 < (int)local_10) {
        local_11 = readChar(this,param_1 + local_c,local_10);
        if (local_11 == '\x01') {
          if (param_2 == param_1[local_c]) {
            param_1[local_c + 1] = '\0';
            return (ulonglong)(local_c + 1);
          }
          local_c = local_c + 1;
        }
        if (local_11 < '\0') {
          return (ulonglong)(uint)(int)local_11;
        }
      }
      uVar2 = timeOut::elapsedTime_ms(local_1c);
    } while (uVar2 <= param_4);
    param_1[local_c] = '\0';
    uVar3 = 0;
  }
  return uVar3;
}

