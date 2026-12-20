'use strict';

const vscode = require('vscode');
const cp = require('child_process');
const fs = require('fs');
const path = require('path');

const TOKEN_TYPES = [
  'keyword',
  'function',
  'variable',
  'type',
  'string',
  'number',
  'comment',
  'operator',
  'boolean'
];

const KDL_EXTENSION_ID = 'kdl-org.kdl';
const KDL_EXTENSION_VERSION = '2.1.3';

let activeClient = null;

function toRange(range) {
  return new vscode.Range(
    range.start.line,
    range.start.character,
    range.end.line,
    range.end.character
  );
}

function severityOf(value) {
  switch (value) {
    case 2: return vscode.DiagnosticSeverity.Warning;
    case 3: return vscode.DiagnosticSeverity.Information;
    case 4: return vscode.DiagnosticSeverity.Hint;
    default: return vscode.DiagnosticSeverity.Error;
  }
}

function workspaceRoot() {
  const folders = vscode.workspace.workspaceFolders;
  if (folders && folders.length > 0) {
    return folders[0].uri.fsPath;
  }
  return process.cwd();
}

function resolveServerCommand(command, cwd) {
  if (path.isAbsolute(command)) {
    return command;
  }
  if (command.includes('/') || command.includes(path.sep)) {
    return path.resolve(cwd, command);
  }
  if (command === 'jah') {
    const local = path.join(cwd, 'bin', 'jah');
    if (fs.existsSync(local)) {
      return local;
    }
  }
  return command;
}

function isRasta(document) {
  return document.languageId === 'rasta';
}

function requireKdlExtension() {
  if (!vscode.extensions || typeof vscode.extensions.getExtension !== 'function') {
    return true;
  }
  const kdl = vscode.extensions.getExtension(KDL_EXTENSION_ID);
  if (!kdl) {
    vscode.window.showErrorMessage(
      `Rasta requires the KDL extension (${KDL_EXTENSION_ID} ${KDL_EXTENSION_VERSION}). ` +
      `Install ${KDL_EXTENSION_ID} and reload VS Code.`
    );
    return false;
  }
  const version = kdl.packageJSON && kdl.packageJSON.version;
  if (version !== KDL_EXTENSION_VERSION) {
    vscode.window.showErrorMessage(
      `Rasta requires KDL extension ${KDL_EXTENSION_ID} version ${KDL_EXTENSION_VERSION}; ` +
      `found ${version || 'unknown'}.`
    );
    return false;
  }
  return true;
}

function maskNonCode(text) {
  const chars = text.split('');
  let i = 0;
  while (i < text.length) {
    const c = text[i];
    if (c === '/' && text[i + 1] === '/') {
      while (i < text.length && text[i] !== '\n') {
        chars[i] = ' ';
        i++;
      }
      continue;
    }
    if (c === '/' && text[i + 1] === '*') {
      chars[i] = ' ';
      chars[i + 1] = ' ';
      i += 2;
      while (i < text.length && !(text[i] === '*' && text[i + 1] === '/')) {
        if (text[i] !== '\n' && text[i] !== '\r') {
          chars[i] = ' ';
        }
        i++;
      }
      if (i < text.length) {
        chars[i] = ' ';
        if (i + 1 < text.length) {
          chars[i + 1] = ' ';
        }
        i += 2;
      }
      continue;
    }
    if (c === '"') {
      chars[i] = ' ';
      i++;
      while (i < text.length) {
        if (text[i] === '\\' && i + 1 < text.length) {
          chars[i] = ' ';
          chars[i + 1] = ' ';
          i += 2;
          continue;
        }
        const d = text[i];
        chars[i] = ' ';
        i++;
        if (d === '"' || d === '\n') {
          break;
        }
      }
      continue;
    }
    i++;
  }
  return chars.join('');
}

function findMain(text) {
  const masked = maskNonCode(text);
  const match = /(^|[^A-Za-z0-9_])(fn\s+main\s*\()/m.exec(masked);
  if (!match) {
    return null;
  }
  return {
    index: match.index + match[1].length,
    length: match[2].length,
    text: match[2]
  };
}

function hasMainMethod(text) {
  return findMain(text) !== null;
}

function shellQuote(value) {
  const text = String(value);
  if (process.platform === 'win32') {
    return '"' + text.replace(/"/g, '\\"') + '"';
  }
  return "'" + text.replace(/'/g, "'\\''") + "'";
}

async function runRastaFile(target) {
  let document = null;
  if (target && typeof target === 'object' && target.fsPath) {
    document = await vscode.workspace.openTextDocument(target);
  } else if (typeof target === 'string') {
    document = await vscode.workspace.openTextDocument(vscode.Uri.parse(target));
  } else if (target && typeof target === 'object' && target.uri) {
    document = await vscode.workspace.openTextDocument(target.uri);
  } else if (vscode.window.activeTextEditor) {
    document = vscode.window.activeTextEditor.document;
  }
  if (!document || !isRasta(document)) {
    vscode.window.showWarningMessage('Rasta: open a Rasta file to run.');
    return false;
  }
  if (!hasMainMethod(document.getText())) {
    vscode.window.showWarningMessage('Rasta: add fn main() before running this file.');
    return false;
  }
  if (document.isDirty) {
    await document.save();
  }
  if (!document.uri || (document.uri.scheme && document.uri.scheme !== 'file')) {
    vscode.window.showWarningMessage('Rasta: save the file before running.');
    return false;
  }
  const config = vscode.workspace.getConfiguration('rasta');
  const configured = config.get('run.command', 'jah');
  const commandPath = resolveServerCommand(configured, workspaceRoot());
  const terminal = vscode.window.createTerminal({ name: 'Rasta Run' });
  terminal.show();
  terminal.sendText(shellQuote(commandPath) + ' run ' + shellQuote(document.uri.fsPath));
  return true;
}

function registerRunSupport(context, log) {
  const lensChanged = new vscode.EventEmitter();
  const provider = {
    onDidChangeCodeLenses: lensChanged.event,
    provideCodeLenses(document) {
      if (!isRasta(document)) {
        return [];
      }
      const main = findMain(document.getText());
      if (!main) {
        return [];
      }
      const range = new vscode.Range(
        document.positionAt(main.index),
        document.positionAt(main.index + main.length)
      );
      return [new vscode.CodeLens(range, {
        title: '▶ Run Rasta File',
        command: 'rasta.run',
        arguments: [document.uri.toString()]
      })];
    }
  };

  async function updateMainContext() {
    let hasMain = false;
    const editor = vscode.window.activeTextEditor;
    if (editor && isRasta(editor.document)) {
      hasMain = hasMainMethod(editor.document.getText());
    }
    try {
      await vscode.commands.executeCommand('setContext', 'rasta.hasMain', hasMain);
    } catch (err) {
      log.appendLine(`[context] ${err.message}`);
    }
  }

  function refresh(document) {
    lensChanged.fire();
    const active = vscode.window.activeTextEditor;
    if (!document || (active && active.document === document)) {
      updateMainContext();
    }
  }

  context.subscriptions.push(
    lensChanged,
    vscode.commands.registerCommand('rasta.run', async (target) => {
      log.appendLine('[run] ' + (target && target.fsPath ? target.fsPath : 'active editor'));
      return runRastaFile(target);
    }),
    vscode.languages.registerCodeLensProvider({ language: 'rasta' }, provider),
    vscode.window.onDidChangeActiveTextEditor(() => updateMainContext()),
    vscode.workspace.onDidChangeTextDocument((event) => {
      if (isRasta(event.document)) {
        refresh(event.document);
      }
    }),
    vscode.workspace.onDidOpenTextDocument((document) => {
      if (isRasta(document)) {
        refresh(document);
      }
    }),
    vscode.workspace.onDidCloseTextDocument((document) => {
      if (isRasta(document)) {
        refresh(null);
      }
    })
  );
  updateMainContext();
}

class LspClient {
  constructor(command, args, cwd, log, onDiagnostics) {
    this.command = command;
    this.args = args;
    this.cwd = cwd;
    this.log = log;
    this.onDiagnostics = onDiagnostics;
    this.nextId = 1;
    this.pending = new Map();
    this.buffer = Buffer.alloc(0);
    this.proc = null;
    this.disposed = false;
    this.failed = false;
    this.ready = new Promise((resolve, reject) => {
      this.resolveReady = resolve;
      this.rejectReady = reject;
    });
    this.start();
  }

  start() {
    const resolved = resolveServerCommand(this.command, this.cwd);
    this.log.appendLine(`[start] ${resolved} ${this.args.join(' ')} (cwd ${this.cwd})`);
    try {
      this.proc = cp.spawn(resolved, this.args, {
        cwd: this.cwd,
        stdio: ['pipe', 'pipe', 'pipe']
      });
    } catch (err) {
      this.fail(err);
      return;
    }
    this.proc.on('spawn', () => this.initialize());
    this.proc.on('error', (err) => {
      this.log.appendLine(`[error] ${err.message}`);
      this.fail(err);
    });
    this.proc.stdout.on('data', (chunk) => this.onData(chunk));
    this.proc.stderr.on('data', (chunk) => this.log.append(chunk.toString()));
    if (this.proc.stdin) {
      this.proc.stdin.on('error', (err) => this.log.appendLine(`[stdin] ${err.message}`));
    }
    this.proc.on('exit', (code, signal) => {
      this.log.appendLine(`[exit] code=${code} signal=${signal}`);
      if (!this.disposed) {
        this.fail(new Error(`language server exited (code ${code})`));
      }
    });
  }

  initialize() {
    const root = workspaceRoot();
    const rootUri = vscode.Uri.file(root).toString();
    this.sendRequestRaw('initialize', {
      processId: process.pid,
      clientInfo: { name: 'rasta-vscode', version: '0.0.1' },
      rootUri,
      workspaceFolders: [{ uri: rootUri, name: path.basename(root) }],
      capabilities: {
        textDocument: {
          synchronization: { dynamicRegistration: false },
          completion: { completionItem: { snippetSupport: false } },
          hover: { contentFormat: ['markdown', 'plaintext'] },
          definition: { linkSupport: false },
          semanticTokens: {
            requests: { full: true },
            tokenTypes: TOKEN_TYPES,
            tokenModifiers: [],
            formats: ['relative']
          },
          publishDiagnostics: { relatedInformation: false }
        },
        workspace: { workspaceFolders: true }
      }
    }).then(() => {
      this.notifyRaw('initialized', {});
      this.resolveReady();
    }).catch((err) => this.fail(err));
  }

  fail(err) {
    if (this.failed) {
      return;
    }
    this.failed = true;
    this.rejectReady(err);
    for (const pending of this.pending.values()) {
      pending.reject(err);
    }
    this.pending.clear();
    if (!this.disposed) {
      vscode.window.showErrorMessage(
        `Rasta: could not start language server (${this.command} ${this.args.join(' ')}): ` +
        `${err.message}. Set rasta.languageServer.command to the jah executable.`
      );
    }
  }

  onData(chunk) {
    this.buffer = Buffer.concat([this.buffer, chunk]);
    while (true) {
      const headerEnd = this.buffer.indexOf('\r\n\r\n');
      if (headerEnd < 0) {
        return;
      }
      const header = this.buffer.slice(0, headerEnd).toString('ascii');
      const match = /content-length:\s*(\d+)/i.exec(header);
      if (!match) {
        this.log.appendLine('[error] LSP header missing Content-Length');
        this.buffer = this.buffer.slice(headerEnd + 4);
        continue;
      }
      const length = parseInt(match[1], 10);
      const total = headerEnd + 4 + length;
      if (this.buffer.length < total) {
        return;
      }
      const body = this.buffer.slice(headerEnd + 4, total).toString('utf8');
      this.buffer = this.buffer.slice(total);
      let message;
      try {
        message = JSON.parse(body);
      } catch (err) {
        this.log.appendLine(`[error] bad JSON from language server: ${err.message}`);
        continue;
      }
      this.handleMessage(message);
    }
  }

  handleMessage(message) {
    if (message.id !== undefined && message.method === undefined) {
      const pending = this.pending.get(message.id);
      if (!pending) {
        return;
      }
      this.pending.delete(message.id);
      if (message.error) {
        pending.reject(new Error(message.error.message || 'LSP error'));
      } else {
        pending.resolve(message.result);
      }
      return;
    }
    if (message.method === undefined) {
      return;
    }
    if (message.id !== undefined) {
      this.send({
        jsonrpc: '2.0',
        id: message.id,
        error: { code: -32601, message: `not supported: ${message.method}` }
      });
      return;
    }
    this.handleNotification(message.method, message.params || {});
  }

  handleNotification(method, params) {
    if (method !== 'textDocument/publishDiagnostics') {
      return;
    }
    const diagnostics = (params.diagnostics || []).map((item) => {
      const diagnostic = new vscode.Diagnostic(
        toRange(item.range),
        item.message,
        severityOf(item.severity)
      );
      diagnostic.source = item.source || 'rasta';
      return diagnostic;
    });
    this.onDiagnostics(params.uri, diagnostics);
  }

  send(message) {
    if (this.disposed || !this.proc || !this.proc.stdin || !this.proc.stdin.writable) {
      throw new Error('language server is not running');
    }
    const body = Buffer.from(JSON.stringify(message), 'utf8');
    const header = Buffer.from(`Content-Length: ${body.length}\r\n\r\n`, 'ascii');
    this.proc.stdin.write(header);
    this.proc.stdin.write(body);
  }

  sendRequestRaw(method, params) {
    return new Promise((resolve, reject) => {
      const id = this.nextId++;
      this.pending.set(id, { resolve, reject });
      try {
        this.send({ jsonrpc: '2.0', id, method, params });
      } catch (err) {
        this.pending.delete(id);
        reject(err);
      }
    });
  }

  async request(method, params) {
    await this.ready;
    return this.sendRequestRaw(method, params);
  }

  notifyRaw(method, params) {
    this.send({ jsonrpc: '2.0', method, params });
  }

  notify(method, params) {
    this.ready.then(() => {
      try {
        this.notifyRaw(method, params);
      } catch (err) {
        this.log.appendLine(`[notify] ${err.message}`);
      }
    }).catch((err) => this.log.appendLine(`[notify] ${err.message}`));
  }

  dispose() {
    if (this.disposed) {
      return;
    }
    this.disposed = true;
    try {
      if (this.proc && this.proc.stdin && this.proc.stdin.writable) {
        this.proc.stdin.write(Buffer.from(
          `Content-Length: ${Buffer.byteLength('{"jsonrpc":"2.0","method":"exit"}', 'utf8')}\r\n\r\n` +
          '{"jsonrpc":"2.0","method":"exit"}',
          'utf8'
        ));
      }
    } catch (err) {
      // Process is already gone.
    }
    for (const pending of this.pending.values()) {
      pending.reject(new Error('language client disposed'));
    }
    this.pending.clear();
    if (this.proc) {
      try {
        this.proc.kill();
      } catch (err) {
        // Process is already gone.
      }
    }
  }
}

function sendOpen(client, document) {
  client.notify('textDocument/didOpen', {
    textDocument: {
      uri: document.uri.toString(),
      languageId: document.languageId,
      version: document.version,
      text: document.getText()
    }
  });
}

function sendChange(client, event) {
  if (!isRasta(event.document) || event.contentChanges.length === 0) {
    return;
  }
  client.notify('textDocument/didChange', {
    textDocument: {
      uri: event.document.uri.toString(),
      version: event.document.version
    },
    contentChanges: [{ text: event.document.getText() }]
  });
}

function sendClose(client, document) {
  if (!isRasta(document)) {
    return;
  }
  client.notify('textDocument/didClose', {
    textDocument: { uri: document.uri.toString() }
  });
}

function registerProviders(context, client, log, diagnostics) {
  const completion = vscode.languages.registerCompletionItemProvider('rasta', {
    async provideCompletionItems(document, position) {
      try {
        const result = await client.request('textDocument/completion', {
          textDocument: { uri: document.uri.toString() },
          position: { line: position.line, character: position.character }
        });
        const items = ((result && result.items) || []).map((item) => {
          let kind = vscode.CompletionItemKind.Text;
          if (item.kind === 14) {
            kind = vscode.CompletionItemKind.Keyword;
          } else if (item.kind === 3) {
            kind = vscode.CompletionItemKind.Function;
          } else if (item.kind === 6) {
            kind = vscode.CompletionItemKind.Variable;
          }
          const entry = new vscode.CompletionItem(item.label, kind);
          entry.detail = item.detail;
          entry.insertText = item.insertText || item.label;
          return entry;
        });
        return new vscode.CompletionList(items, Boolean(result && result.isIncomplete));
      } catch (err) {
        log.appendLine(`[completion] ${err.message}`);
        return new vscode.CompletionList([], false);
      }
    }
  }, '.');

  const hover = vscode.languages.registerHoverProvider('rasta', {
    async provideHover(document, position) {
      try {
        const result = await client.request('textDocument/hover', {
          textDocument: { uri: document.uri.toString() },
          position: { line: position.line, character: position.character }
        });
        if (!result || !result.contents) {
          return undefined;
        }
        const value = typeof result.contents === 'string'
          ? result.contents
          : result.contents.value;
        const range = result.range ? toRange(result.range) : undefined;
        return new vscode.Hover(new vscode.MarkdownString(value), range);
      } catch (err) {
        log.appendLine(`[hover] ${err.message}`);
        return undefined;
      }
    }
  });

  const definition = vscode.languages.registerDefinitionProvider('rasta', {
    async provideDefinition(document, position) {
      try {
        const result = await client.request('textDocument/definition', {
          textDocument: { uri: document.uri.toString() },
          position: { line: position.line, character: position.character }
        });
        if (!result) {
          return undefined;
        }
        const entries = Array.isArray(result) ? result : [result];
        return entries.map((entry) => new vscode.Location(
          vscode.Uri.parse(entry.uri),
          toRange(entry.range)
        ));
      } catch (err) {
        log.appendLine(`[definition] ${err.message}`);
        return undefined;
      }
    }
  });

  const legend = new vscode.SemanticTokensLegend(TOKEN_TYPES, []);
  const semanticTokens = vscode.languages.registerDocumentSemanticTokensProvider('rasta', {
    async provideDocumentSemanticTokens(document) {
      try {
        const result = await client.request('textDocument/semanticTokens/full', {
          textDocument: { uri: document.uri.toString() }
        });
        const data = (result && result.data) || [];
        const builder = new vscode.SemanticTokensBuilder(legend);
        let line = 0;
        let start = 0;
        for (let i = 0; i + 4 < data.length; i += 5) {
          const deltaLine = data[i];
          const deltaStart = data[i + 1];
          line += deltaLine;
          start = deltaLine === 0 ? start + deltaStart : deltaStart;
          builder.push(line, start, data[i + 2], data[i + 3], 0);
        }
        return builder.build();
      } catch (err) {
        log.appendLine(`[semanticTokens] ${err.message}`);
        return undefined;
      }
    }
  }, legend);

  context.subscriptions.push(completion, hover, definition, semanticTokens, diagnostics);
}


function registerDebugSupport(context, log) {
  if (!vscode.debug || typeof vscode.debug.registerDebugConfigurationProvider !== 'function') {
    return;
  }
  const provider = {
    resolveDebugConfiguration(folder, config) {
      if (!config.type && !config.request && !config.name) {
        const editor = vscode.window.activeTextEditor;
        if (editor && isRasta(editor.document)) {
          config.type = 'rasta';
          config.request = 'launch';
          config.name = 'Debug Rasta File';
          config.program = editor.document.uri.fsPath;
        }
      }
      if (!config.type) {
        config.type = 'rasta';
      }
      if (!config.request) {
        config.request = 'launch';
      }
      if (!config.name) {
        config.name = 'Debug Rasta File';
      }
      if (config.stopOnEntry === undefined) {
        config.stopOnEntry = true;
      }
      if (config.stopOnPanic === undefined) {
        config.stopOnPanic = true;
      }
      if (config.stopOnErr === undefined) {
        config.stopOnErr = false;
      }
      if (!config.program) {
        vscode.window.showWarningMessage('Rasta: set "program" to a .rasta file to debug.');
        return undefined;
      }
      return config;
    },
    resolveDebugConfigurationWithSubstitutedVariables(folder, config) {
      if (!config.program || config.program === '${file}') {
        vscode.window.showWarningMessage('Rasta: save the active file and set "program" to a .rasta file to debug.');
        return undefined;
      }
      return config;
    }
  };
  context.subscriptions.push(
    vscode.debug.registerDebugConfigurationProvider('rasta', provider),
    vscode.debug.registerDebugAdapterDescriptorFactory('rasta', {
      createDebugAdapterDescriptor(session) {
        const config = vscode.workspace.getConfiguration('rasta');
        const command = resolveServerCommand(
          config.get('debug.command', 'jah'),
          workspaceRoot()
        );
        return new vscode.DebugAdapterExecutable(command, ['debug'], {
          cwd: workspaceRoot()
        });
      }
    })
  );
}

function activate(context) {
  if (!requireKdlExtension()) {
    return;
  }
  const output = vscode.window.createOutputChannel('Rasta LSP');
  const diagnostics = vscode.languages.createDiagnosticCollection('rasta');
  context.subscriptions.push(output, diagnostics);

  const config = vscode.workspace.getConfiguration('rasta');
  const command = config.get('languageServer.command', 'jah');
  const args = config.get('languageServer.args', ['serve']);
  const cwd = workspaceRoot();

  const client = new LspClient(
    command,
    Array.isArray(args) ? args : ['serve'],
    cwd,
    output,
    (uri, items) => diagnostics.set(vscode.Uri.parse(uri), items)
  );
  activeClient = client;
  context.subscriptions.push({ dispose: () => client.dispose() });

  registerProviders(context, client, output, diagnostics);
  registerRunSupport(context, output);
  registerDebugSupport(context, output);

  context.subscriptions.push(
    vscode.workspace.onDidOpenTextDocument((document) => {
      if (isRasta(document)) {
        sendOpen(client, document);
      }
    }),
    vscode.workspace.onDidChangeTextDocument((event) => sendChange(client, event)),
    vscode.workspace.onDidCloseTextDocument((document) => sendClose(client, document))
  );

  for (const document of vscode.workspace.textDocuments) {
    if (isRasta(document)) {
      sendOpen(client, document);
    }
  }
}

function deactivate() {
  if (activeClient) {
    activeClient.dispose();
    activeClient = null;
  }
}

module.exports = {
  activate,
  deactivate,
  hasMainMethod,
  findMain,
  requireKdlExtension,
  registerDebugSupport,
  KDL_EXTENSION_ID,
  KDL_EXTENSION_VERSION
};
