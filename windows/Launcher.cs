// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
// yuphy.exe as one file. The program with its Java lies inside as an archive: the first start unpacks it
// into %LOCALAPPDATA%\yuphy, the next ones open it at once. Nothing is installed, nothing goes to the registry.
// start.ps1 compiles this with the C# compiler that every Windows has, so only C# 5 is used here.
using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;

static class Launcher
{
    const string Name = "yuphy";

    [STAThread]
    static int Main(string[] args)
    {
        try
        {
            string root = Environment.GetEnvironmentVariable("YUPHY_UNPACK");
            if (string.IsNullOrEmpty(root)) root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), Name);
            string id = ReadId();
            string home = Path.Combine(root, id);
            string program = Path.Combine(home, Name, Name + ".exe");
            // two quick double clicks must not unpack the same files twice
            using (Mutex one = new Mutex(false, "yuphy-unpack-" + id))
            {
                try { one.WaitOne(); } catch (AbandonedMutexException) { }
                try
                {
                    if (!File.Exists(Path.Combine(home, "ready"))) Unpack(root, home);
                }
                finally { one.ReleaseMutex(); }
            }
            ProcessStartInfo start = new ProcessStartInfo(program, Join(args));
            start.UseShellExecute = false;
            start.WorkingDirectory = Environment.CurrentDirectory;
            Process.Start(start);
            RemoveOld(root, id);
            return 0;
        }
        catch (Exception e)
        {
            if (Environment.GetEnvironmentVariable("YUPHY_QUIET") != null) Console.Error.WriteLine(e);
            else MessageBox.Show("yuphy IDE did not start.\n\n" + e.Message, "yuphy IDE", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    static Stream Inside(string name)
    {
        Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream(name);
        if (s == null) throw new IOException("The file is damaged: \"" + name + "\" is missing. Download it again.");
        return s;
    }

    static string ReadId()
    {
        using (StreamReader r = new StreamReader(Inside("id"))) return r.ReadToEnd().Trim();
    }

    /// Unpacks next to the final place and renames at the end: an interrupted start leaves nothing half done.
    static void Unpack(string root, string home)
    {
        string part = home + ".part";
        if (Directory.Exists(part)) Directory.Delete(part, true);
        if (Directory.Exists(home)) Directory.Delete(home, true);
        Directory.CreateDirectory(part);
        Progress window = null;
        if (Environment.GetEnvironmentVariable("YUPHY_QUIET") == null) window = new Progress();
        try
        {
            string inside = Path.GetFullPath(part) + Path.DirectorySeparatorChar;
            using (Stream s = Inside("app"))
            using (ZipArchive zip = new ZipArchive(s, ZipArchiveMode.Read))
            {
                int done = 0;
                foreach (ZipArchiveEntry e in zip.Entries)
                {
                    string name = e.FullName.Replace('\\', Path.DirectorySeparatorChar).Replace('/', Path.DirectorySeparatorChar);
                    string to = Path.GetFullPath(Path.Combine(part, name));
                    if (!to.StartsWith(inside, StringComparison.OrdinalIgnoreCase)) throw new IOException("The file is damaged. Download it again.");
                    if (name.EndsWith(Path.DirectorySeparatorChar.ToString())) Directory.CreateDirectory(to);
                    else
                    {
                        Directory.CreateDirectory(Path.GetDirectoryName(to));
                        using (Stream from = e.Open())
                        using (FileStream file = File.Create(to)) from.CopyTo(file, 1 << 16);
                    }
                    done++;
                    if (window != null) window.Show(done * 100 / zip.Entries.Count);
                }
            }
            File.WriteAllText(Path.Combine(part, "ready"), "");
            Move(part, home);
        }
        finally
        {
            if (window != null) window.Close();
        }
    }

    /// An antivirus may still be looking at the new files.
    static void Move(string from, string to)
    {
        for (int i = 0; ; i++)
        {
            try { Directory.Move(from, to); return; }
            catch (IOException) { if (i == 20) throw; }
            catch (UnauthorizedAccessException) { if (i == 20) throw; }
            Thread.Sleep(500);
        }
    }

    /// Earlier versions; one that is open now stays until the next time.
    static void RemoveOld(string root, string id)
    {
        foreach (string d in Directory.GetDirectories(root))
        {
            string name = Path.GetFileName(d);
            if (name == id || !File.Exists(Path.Combine(d, "ready"))) continue;
            try
            {
                string gone = d + ".old";
                Directory.Move(d, gone);
                Directory.Delete(gone, true);
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
    }

    /// Puts arguments together so that the program gets them unchanged.
    static string Join(string[] args)
    {
        StringBuilder all = new StringBuilder();
        foreach (string a in args)
        {
            if (all.Length > 0) all.Append(' ');
            all.Append('"');
            int slashes = 0;
            foreach (char ch in a)
            {
                if (ch == '\\') { slashes++; continue; }
                all.Append('\\', ch == '"' ? slashes * 2 + 1 : slashes);
                slashes = 0;
                all.Append(ch);
            }
            all.Append('\\', slashes * 2).Append('"');
        }
        return all.ToString();
    }

    /// A small window for the first start, on its own thread so that it does not freeze.
    class Progress
    {
        Form form;
        ProgressBar bar;
        readonly ManualResetEvent shown = new ManualResetEvent(false);
        int last = -1;

        public Progress()
        {
            Thread t = new Thread(Run);
            t.SetApartmentState(ApartmentState.STA);
            t.IsBackground = true;
            t.Start();
            shown.WaitOne(5000);
        }

        void Run()
        {
            Application.EnableVisualStyles();
            form = new Form();
            form.Text = "yuphy IDE";
            form.FormBorderStyle = FormBorderStyle.FixedDialog;
            form.ControlBox = false;
            form.StartPosition = FormStartPosition.CenterScreen;
            form.ClientSize = new System.Drawing.Size(360, 84);
            Label text = new Label();
            text.Text = "Preparing the first start...";
            text.SetBounds(16, 14, 328, 20);
            bar = new ProgressBar();
            bar.SetBounds(16, 42, 328, 20);
            form.Controls.Add(text);
            form.Controls.Add(bar);
            form.Shown += delegate { shown.Set(); };
            Application.Run(form);
        }

        public void Show(int percent)
        {
            if (percent == last || form == null || !form.IsHandleCreated) return;
            last = percent;
            form.BeginInvoke((MethodInvoker)delegate { bar.Value = Math.Min(100, percent); });
        }

        public void Close()
        {
            if (form != null && form.IsHandleCreated) form.BeginInvoke((MethodInvoker)delegate { form.Close(); });
        }
    }
}
