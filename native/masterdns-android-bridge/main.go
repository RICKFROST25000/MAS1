package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"context"
	"errors"
	"sync"
	"time"

	"masterdnsvpn-go/internal/client"
	"masterdnsvpn-go/internal/config"
)

var engine = struct {
	sync.Mutex
	running  bool
	cancel   context.CancelFunc
	done     chan struct{}
	lastErr  string
}{}

//export GoMasterDnsStart
func GoMasterDnsStart(configPath, resolversPath, logPath *C.char) C.int {
	if configPath == nil || resolversPath == nil {
		setLastError("MasterDnsVPN config path and resolver path are required")
		return 0
	}

	engine.Lock()
	if engine.running {
		engine.Unlock()
		setLastError("MasterDnsVPN is already running")
		return 0
	}
	engine.lastErr = ""
	engine.Unlock()

	resolverFile := C.GoString(resolversPath)
	overrides := config.ClientConfigOverrides{
		ResolversFilePath: &resolverFile,
	}

	logFile := ""
	if logPath != nil {
		logFile = C.GoString(logPath)
	}

	app, err := client.Bootstrap(C.GoString(configPath), logFile, overrides)
	if err != nil {
		setLastError(err.Error())
		return 0
	}

	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan struct{})

	engine.Lock()
	if engine.running {
		engine.Unlock()
		cancel()
		setLastError("Another MasterDnsVPN start completed concurrently")
		return 0
	}
	engine.running = true
	engine.cancel = cancel
	engine.done = done
	engine.lastErr = ""
	engine.Unlock()

	go func() {
		runErr := app.Run(ctx)
		engine.Lock()
		if runErr != nil && !errors.Is(runErr, context.Canceled) {
			engine.lastErr = runErr.Error()
		}
		engine.running = false
		engine.cancel = nil
		close(done)
		engine.Unlock()
	}()

	return 1
}

//export GoMasterDnsStop
func GoMasterDnsStop() C.int {
	engine.Lock()
	if !engine.running {
		engine.Unlock()
		return 1
	}
	cancel := engine.cancel
	done := engine.done
	engine.Unlock()

	if cancel != nil {
		cancel()
	}

	select {
	case <-done:
		return 1
	case <-time.After(10 * time.Second):
		setLastError("Timed out while stopping MasterDnsVPN")
		return 0
	}
}

//export GoMasterDnsIsRunning
func GoMasterDnsIsRunning() C.int {
	engine.Lock()
	defer engine.Unlock()
	if engine.running {
		return 1
	}
	return 0
}

//export GoMasterDnsLastError
func GoMasterDnsLastError() *C.char {
	engine.Lock()
	message := engine.lastErr
	engine.Unlock()
	return C.CString(message)
}

func setLastError(message string) {
	engine.Lock()
	engine.lastErr = message
	engine.Unlock()
}

func main() {}
