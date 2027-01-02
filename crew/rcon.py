import fcntl,os,socket,struct,sys,tempfile
def rcon(c,port=25575,pw="crew",t=240):
    """One command and its answer. One at a time: the server keeps a single answer for everyone who asks, and two askers at once get each other's."""
    with open(os.path.join(tempfile.gettempdir(),f"nightcrew-rcon-{port}"),"w") as one:
        fcntl.flock(one,fcntl.LOCK_EX); return ask(c,port,pw,t)
def ask(c,port,pw,t):
    s=socket.create_connection(("127.0.0.1",port),t); 
    def snd(i,k,b): d=struct.pack("<ii",i,k)+b.encode()+b"\0\0"; s.sendall(struct.pack("<i",len(d))+d)
    def rx(n):
        b=b""
        while len(b)<n:
            x=s.recv(n-len(b)); 
            if not x: raise IOError("closed")
            b+=x
        return b
    def rcv(): n=struct.unpack("<i",rx(4))[0]; d=rx(n); return struct.unpack("<i",d[:4])[0],d[8:-2].decode("utf8","replace")
    snd(1,3,pw); rcv(); snd(2,2,c); i,out=rcv()
    # (the server drops a connection whose messages arrive together, so the end marker waits for the first answer)
    snd(3,2,"")
    while True:
        i,b=rcv()
        if i==3: break
        out+=b
    s.close(); return out
if __name__=="__main__": print(rcon(" ".join(sys.argv[1:])))
