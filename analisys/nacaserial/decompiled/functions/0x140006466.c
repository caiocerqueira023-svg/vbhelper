// rea decompile_all
// name: serialib::openDevice
// address: 0x140006466
// body: available
// range: 0x140006466-0x1400068a7 inclusive
// non_contiguous: false
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* serialib::openDevice(char const*, unsigned int, SerialDataBits, SerialParity, SerialStopBits) */

undefined8 __thiscall
serialib::openDevice(serialib *this,LPCSTR param_1,uint param_2,int param_4,int param_5,int param_6)

{
  DWORD DVar1;
  BOOL BVar2;
  HANDLE pvVar3;
  undefined8 uVar4;
  _DCB local_28;
  BYTE local_b;
  BYTE local_a;
  BYTE local_9;
  
  pvVar3 = CreateFileA(param_1,0xc0000000,0,(LPSECURITY_ATTRIBUTES)0x0,3,0,(HANDLE)0x0);
  *(HANDLE *)(this + 8) = pvVar3;
  if (*(longlong *)(this + 8) == -1) {
    DVar1 = GetLastError();
    if (DVar1 != 2) {
      return 0xfffffffe;
    }
    return 0xffffffff;
  }
  local_28.DCBlength = 0x1c;
  BVar2 = GetCommState(*(HANDLE *)(this + 8),&local_28);
  if (BVar2 != 0) {
    if (param_2 == 0x3e800) {
      local_28.BaudRate = 0x3e800;
    }
    else {
      if (0x3e800 < param_2) {
        return 0xfffffffc;
      }
      if (param_2 == 0x1f400) {
        local_28.BaudRate = 0x1f400;
      }
      else {
        if (0x1f400 < param_2) {
          return 0xfffffffc;
        }
        if (param_2 == 0x1c200) {
          local_28.BaudRate = 0x1c200;
        }
        else {
          if (0x1c200 < param_2) {
            return 0xfffffffc;
          }
          if (param_2 == 0xe100) {
            local_28.BaudRate = 0xe100;
          }
          else {
            if (0xe100 < param_2) {
              return 0xfffffffc;
            }
            if (param_2 == 56000) {
              local_28.BaudRate = 56000;
            }
            else {
              if (56000 < param_2) {
                return 0xfffffffc;
              }
              if (param_2 == 0x9600) {
                local_28.BaudRate = 0x9600;
              }
              else {
                if (0x9600 < param_2) {
                  return 0xfffffffc;
                }
                if (param_2 == 0x4b00) {
                  local_28.BaudRate = 0x4b00;
                }
                else {
                  if (0x4b00 < param_2) {
                    return 0xfffffffc;
                  }
                  if (param_2 == 0x3840) {
                    local_28.BaudRate = 0x3840;
                  }
                  else {
                    if (0x3840 < param_2) {
                      return 0xfffffffc;
                    }
                    if (param_2 == 0x2580) {
                      local_28.BaudRate = 0x2580;
                    }
                    else {
                      if (0x2580 < param_2) {
                        return 0xfffffffc;
                      }
                      if (param_2 == 0x12c0) {
                        local_28.BaudRate = 0x12c0;
                      }
                      else {
                        if (0x12c0 < param_2) {
                          return 0xfffffffc;
                        }
                        if (param_2 == 0x960) {
                          local_28.BaudRate = 0x960;
                        }
                        else {
                          if (0x960 < param_2) {
                            return 0xfffffffc;
                          }
                          if (param_2 == 0x4b0) {
                            local_28.BaudRate = 0x4b0;
                          }
                          else {
                            if (0x4b0 < param_2) {
                              return 0xfffffffc;
                            }
                            if (param_2 == 600) {
                              local_28.BaudRate = 600;
                            }
                            else {
                              if (600 < param_2) {
                                return 0xfffffffc;
                              }
                              if (param_2 == 0x6e) {
                                local_28.BaudRate = 0x6e;
                              }
                              else {
                                if (param_2 != 300) {
                                  return 0xfffffffc;
                                }
                                local_28.BaudRate = 300;
                              }
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
    if (param_4 == 4) {
      local_9 = '\x10';
    }
    else {
      if (4 < param_4) {
        return 0xfffffff9;
      }
      if (param_4 == 3) {
        local_9 = '\b';
      }
      else {
        if (3 < param_4) {
          return 0xfffffff9;
        }
        if (param_4 == 2) {
          local_9 = '\a';
        }
        else {
          if (2 < param_4) {
            return 0xfffffff9;
          }
          if (param_4 == 0) {
            local_9 = '\x05';
          }
          else {
            if (param_4 != 1) {
              return 0xfffffff9;
            }
            local_9 = '\x06';
          }
        }
      }
    }
    if (param_6 == 2) {
      local_a = '\x02';
    }
    else {
      if (2 < param_6) {
        return 0xfffffff8;
      }
      if (param_6 == 0) {
        local_a = '\0';
      }
      else {
        if (param_6 != 1) {
          return 0xfffffff8;
        }
        local_a = '\x01';
      }
    }
    if (param_5 == 4) {
      local_b = '\x04';
    }
    else {
      if (4 < param_5) {
        return 0xfffffff7;
      }
      if (param_5 == 3) {
        local_b = '\x03';
      }
      else {
        if (3 < param_5) {
          return 0xfffffff7;
        }
        if (param_5 == 2) {
          local_b = '\x01';
        }
        else {
          if (2 < param_5) {
            return 0xfffffff7;
          }
          if (param_5 == 0) {
            local_b = '\0';
          }
          else {
            if (param_5 != 1) {
              return 0xfffffff7;
            }
            local_b = '\x02';
          }
        }
      }
    }
    local_28.ByteSize = local_9;
    local_28.StopBits = local_a;
    local_28.Parity = local_b;
    BVar2 = SetCommState(*(HANDLE *)(this + 8),&local_28);
    if (BVar2 == 0) {
      uVar4 = 0xfffffffb;
    }
    else {
      *(undefined4 *)(this + 0x10) = 0;
      *(undefined4 *)(this + 0x18) = 0xffffffff;
      *(undefined4 *)(this + 0x14) = 0;
      *(undefined4 *)(this + 0x20) = 0xffffffff;
      *(undefined4 *)(this + 0x1c) = 0;
      BVar2 = SetCommTimeouts(*(HANDLE *)(this + 8),(LPCOMMTIMEOUTS)(this + 0x10));
      if (BVar2 == 0) {
        uVar4 = 0xfffffffa;
      }
      else {
        uVar4 = 1;
      }
    }
    return uVar4;
  }
  return 0xfffffffd;
}

